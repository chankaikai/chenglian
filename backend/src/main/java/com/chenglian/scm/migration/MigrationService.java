package com.chenglian.scm.migration;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Stream;
import java.util.zip.*;

/**
 * 数据迁移中心：把整个系统的数据（全部业务表 + 上传文件）导出成一个 zip，在新系统里上传后自动还原。
 * 包内结构：manifest.json、tables/&lt;表名&gt;.jsonl（每行一条记录）、files/&lt;相对路径&gt;（上传目录里的文件）。
 * 导入采用「覆盖」：先清空当前库里除系统开关外的所有表，再写入包里的数据，整个过程在一个事务里，失败会整体回滚。
 */
@Service
public class MigrationService {

    public static final int FORMAT = 1;
    private static final Set<String> SKIP = Set.of("sys_flag");
    private static final String BACKUP_DIR = "migration-backups";
    private static final String B64 = "base64:";

    private final JdbcTemplate db;
    private final Path uploadRoot;
    private final ObjectMapper json = new ObjectMapper();

    public MigrationService(JdbcTemplate db, @Value("${scm.upload-dir:/data/uploads}") String uploadDir) {
        this.db = db;
        this.uploadRoot = Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    // ------------------------------------------------------------ 元数据
    private List<String> tables() {
        List<String> all = db.queryForList("SELECT table_name FROM information_schema.tables WHERE table_schema=DATABASE() AND table_type='BASE TABLE' ORDER BY table_name", String.class);
        List<String> out = new ArrayList<>();
        for (String t : all) if (!SKIP.contains(t.toLowerCase(Locale.ROOT))) out.add(t);
        return out;
    }

    private List<String> columns(String table) {
        return db.queryForList("SELECT column_name FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name=? AND (extra IS NULL OR extra NOT LIKE '%GENERATED%') ORDER BY ordinal_position", String.class, table);
    }

    private static String q(String ident) {
        if (!ident.matches("[A-Za-z0-9_]+")) throw new IllegalArgumentException("非法表名或列名：" + ident);
        return "`" + ident + "`";
    }

    /** 当前系统各表的记录数与上传文件大小，用于导出前预览。 */
    public Map<String, Object> info() {
        List<Map<String, Object>> rows = new ArrayList<>();
        long total = 0;
        for (String t : tables()) {
            Long n = db.queryForObject("SELECT COUNT(*) FROM " + q(t), Long.class);
            if (n != null && n > 0) { rows.add(Map.of("table", t, "rows", n)); total += n; }
        }
        long[] size = {0}; long[] cnt = {0};
        if (Files.isDirectory(uploadRoot)) {
            try (Stream<Path> w = Files.walk(uploadRoot)) {
                w.filter(Files::isRegularFile).filter(p -> !inBackup(p)).forEach(p -> { try { size[0] += Files.size(p); cnt[0]++; } catch (IOException ignored) { /* 跳过 */ } });
            } catch (IOException ignored) { /* 统计失败不影响 */ }
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("tables", rows); m.put("totalRows", total); m.put("fileCount", cnt[0]); m.put("fileBytes", size[0]); m.put("format", FORMAT);
        return m;
    }

    private boolean inBackup(Path p) { return uploadRoot.resolve(BACKUP_DIR).equals(p) || p.startsWith(uploadRoot.resolve(BACKUP_DIR)); }

    // ------------------------------------------------------------ 导出
    private static Object norm(Object v) {
        if (v == null) return null;
        if (v instanceof byte[] b) return B64 + Base64.getEncoder().encodeToString(b);
        if (v instanceof Boolean b) return b ? 1 : 0;
        if (v instanceof LocalDateTime t) return t.toString().replace('T', ' ');
        if (v instanceof BigDecimal d) return d.toPlainString();
        if (v instanceof Number) return v;
        return String.valueOf(v);
    }

    public void export(OutputStream os, boolean withFiles, String by) throws IOException {
        List<String> tbs = tables();
        Map<String, Object> manifest = new LinkedHashMap<>();
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String t : tbs) counts.put(t, db.queryForObject("SELECT COUNT(*) FROM " + q(t), Long.class));
        manifest.put("app", "chenglian-scm"); manifest.put("format", FORMAT); manifest.put("exportedAt", LocalDateTime.now().toString());
        manifest.put("exportedBy", by); manifest.put("withFiles", withFiles); manifest.put("tables", counts);
        try (ZipOutputStream zos = new ZipOutputStream(os, StandardCharsets.UTF_8)) {
            zos.setLevel(6);
            put(zos, "manifest.json", json.writerWithDefaultPrettyPrinter().writeValueAsBytes(manifest));
            for (String t : tbs) {
                if (counts.get(t) == 0) continue;
                zos.putNextEntry(new ZipEntry("tables/" + t + ".jsonl"));
                Writer w = new BufferedWriter(new OutputStreamWriter(zos, StandardCharsets.UTF_8));
                int page = 1000;
                for (long off = 0; off < counts.get(t) + page; off += page) {
                    List<Map<String, Object>> rows = db.queryForList("SELECT * FROM " + q(t) + " LIMIT " + page + " OFFSET " + off);
                    if (rows.isEmpty()) break;
                    for (Map<String, Object> r : rows) {
                        Map<String, Object> line = new LinkedHashMap<>();
                        r.forEach((k, v) -> line.put(k, norm(v)));
                        w.write(json.writeValueAsString(line)); w.write('\n');
                    }
                }
                w.flush(); zos.closeEntry();
            }
            if (withFiles && Files.isDirectory(uploadRoot)) {
                List<Path> files;
                try (Stream<Path> w = Files.walk(uploadRoot)) { files = w.filter(Files::isRegularFile).filter(p -> !inBackup(p)).toList(); }
                for (Path p : files) {
                    zos.putNextEntry(new ZipEntry("files/" + uploadRoot.relativize(p).toString().replace('\\', '/')));
                    Files.copy(p, zos); zos.closeEntry();
                }
            }
        }
    }

    private static void put(ZipOutputStream z, String name, byte[] data) throws IOException { z.putNextEntry(new ZipEntry(name)); z.write(data); z.closeEntry(); }

    // ------------------------------------------------------------ 导入
    /** 读取 zip 的清单（不改动任何数据），用于上传后让用户确认。 */
    public Map<String, Object> inspect(Path zipFile) throws IOException {
        try (ZipFile z = new ZipFile(zipFile.toFile())) {
            Map<String, Object> m = manifest(z);
            long rows = 0;
            Object t = m.get("tables");
            if (t instanceof Map<?, ?> mm) for (Object v : mm.values()) rows += ((Number) v).longValue();
            long files = z.stream().filter(e -> e.getName().startsWith("files/") && !e.isDirectory()).count();
            m.put("totalRows", rows); m.put("fileCount", files);
            return m;
        }
    }

    private Map<String, Object> manifest(ZipFile z) throws IOException {
        ZipEntry e = z.getEntry("manifest.json");
        if (e == null) throw new IllegalArgumentException("这不是澄链的迁移包（缺少 manifest.json）");
        Map<String, Object> m = json.readValue(z.getInputStream(e), new TypeReference<LinkedHashMap<String, Object>>() {});
        if (!"chenglian-scm".equals(m.get("app"))) throw new IllegalArgumentException("这不是澄链的迁移包");
        if (!(m.get("format") instanceof Number n) || n.intValue() > FORMAT) throw new IllegalArgumentException("迁移包版本高于当前系统，请先升级系统");
        return m;
    }

    public Map<String, Object> restore(Path zipFile) throws IOException {
        Map<String, Object> out = new LinkedHashMap<>();
        List<String> warnings = new ArrayList<>();
        try (ZipFile z = new ZipFile(zipFile.toFile())) {
            manifest(z);
            // 1. 先备份当前数据（只含数据表，不含文件），万一导错还能找回
            Path bdir = uploadRoot.resolve(BACKUP_DIR);
            Files.createDirectories(bdir);
            Path backup = bdir.resolve("before-import-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".zip");
            try (OutputStream bo = Files.newOutputStream(backup)) { export(bo, false, "auto-backup"); }
            out.put("backup", uploadRoot.relativize(backup).toString().replace('\\', '/'));

            // 2. 在同一个连接、同一个事务里：清空 → 写入
            Set<String> target = new HashSet<>(tables());
            long[] total = {0}; int[] tcount = {0};
            db.execute((ConnectionCallback<Void>) con -> {
                boolean auto = con.getAutoCommit();
                try {
                    con.setAutoCommit(false);
                    try (Statement s = con.createStatement()) {
                        s.execute("SET FOREIGN_KEY_CHECKS=0");
                        for (String t : target) s.execute("DELETE FROM " + q(t));
                    }
                    Enumeration<? extends ZipEntry> en = z.entries();
                    while (en.hasMoreElements()) {
                        ZipEntry e = en.nextElement();
                        String n = e.getName();
                        if (!n.startsWith("tables/") || !n.endsWith(".jsonl")) continue;
                        String t = n.substring(7, n.length() - 6);
                        if (!target.contains(t)) { warnings.add("当前系统没有表 " + t + "，已跳过"); continue; }
                        total[0] += loadTable(con, t, z.getInputStream(e), warnings); tcount[0]++;
                    }
                    try (Statement s = con.createStatement()) { s.execute("SET FOREIGN_KEY_CHECKS=1"); }
                    con.commit();
                } catch (Exception ex) {
                    con.rollback();
                    throw new IllegalArgumentException("导入失败，已整体回滚，现有数据没有改变：" + ex.getMessage());
                } finally {
                    try { con.setAutoCommit(auto); } catch (Exception ignored) { /* 连接即将归还 */ }
                }
                return null;
            });
            out.put("tables", tcount[0]); out.put("rows", total[0]);

            // 3. 还原文件（只在数据库事务成功后做）
            int files = 0;
            Enumeration<? extends ZipEntry> en = z.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (e.isDirectory() || !e.getName().startsWith("files/")) continue;
                Path dest = uploadRoot.resolve(e.getName().substring(6)).normalize();
                if (!dest.startsWith(uploadRoot) || dest.startsWith(uploadRoot.resolve(BACKUP_DIR))) { warnings.add("已跳过不安全的路径：" + e.getName()); continue; }
                Files.createDirectories(dest.getParent());
                try (InputStream in = z.getInputStream(e)) { Files.copy(in, dest, StandardCopyOption.REPLACE_EXISTING); }
                files++;
            }
            out.put("files", files);
        }
        out.put("warnings", warnings);
        return out;
    }

    private long loadTable(Connection con, String table, InputStream in, List<String> warnings) throws Exception {
        Set<String> cols = new LinkedHashSet<>(columns(table));
        List<String> use = null;
        PreparedStatement ps = null;
        long n = 0; int batch = 0;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isBlank()) continue;
                Map<String, Object> row = json.readValue(line, new TypeReference<LinkedHashMap<String, Object>>() {});
                if (use == null) {
                    use = new ArrayList<>();
                    for (String k : row.keySet()) { if (cols.contains(k)) use.add(k); else warnings.add(table + "." + k + " 在当前系统不存在，已忽略"); }
                    if (use.isEmpty()) { warnings.add("表 " + table + " 没有可导入的列"); return 0; }
                    StringBuilder sb = new StringBuilder("INSERT INTO " + q(table) + "(");
                    StringBuilder qs = new StringBuilder();
                    for (String c : use) { sb.append(q(c)).append(','); qs.append("?,"); }
                    sb.setLength(sb.length() - 1); qs.setLength(qs.length() - 1);
                    ps = con.prepareStatement(sb + ") VALUES(" + qs + ")");
                }
                int i = 1;
                for (String c : use) {
                    Object v = row.get(c);
                    if (v instanceof String s && s.startsWith(B64)) v = Base64.getDecoder().decode(s.substring(B64.length()));
                    ps.setObject(i++, v);
                }
                ps.addBatch(); n++;
                if (++batch >= 500) { ps.executeBatch(); batch = 0; }
            }
            if (ps != null && batch > 0) ps.executeBatch();
        } catch (Exception ex) {
            throw new Exception("表 " + table + "：" + ex.getMessage(), ex);
        } finally {
            if (ps != null) ps.close();
        }
        return n;
    }
}
