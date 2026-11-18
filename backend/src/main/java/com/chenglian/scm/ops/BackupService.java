package com.chenglian.scm.ops;

import com.chenglian.scm.common.BizException;
import com.chenglian.scm.security.SessionGuard;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * 数据库逻辑备份与恢复（纯 JDBC，不依赖 mysqldump）。
 * 文件格式：gzip 压缩的文本，每张表一行表头 {"t":表名,"cols":[...]}，后面每行一个 JSON 数组表示一行数据。
 * 范围：整库全量，不含上传的附件文件；不支持增量备份和时间点恢复。
 */
@Service
@RequiredArgsConstructor
public class BackupService {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final String B64 = "\u0000b64:";
    private static final java.util.regex.Pattern NAME = java.util.regex.Pattern.compile("^backup-\\d{8}-\\d{6}-(auto|manual|pre)\\.json\\.gz$");
    private static final Set<String> SKIP = Set.of("sys_backup");

    private final JdbcTemplate jdbc;
    private final OpsConfig config;
    private final SessionGuard sessions;
    private final ObjectMapper mapper = new ObjectMapper();
    private final Object lock = new Object();

    @Value("${scm.upload-dir:/data/uploads}")
    private String uploadDir;

    public Path dir() throws IOException {
        Path d = Paths.get(uploadDir).toAbsolutePath().normalize().resolve("backups");
        Files.createDirectories(d);
        return d;
    }

    public Path file(String name) throws IOException {
        if (name == null || !NAME.matcher(name).matches()) throw new BizException("备份文件名不合法");
        Path p = dir().resolve(name).normalize();
        if (!p.startsWith(dir()) || !Files.isRegularFile(p)) throw new BizException("备份文件不存在");
        return p;
    }

    @Scheduled(cron = "0 0 2 * * *")
    public void auto() {
        if (!config.on("backup_auto", true)) return;
        try {
            backup("AUTO", "system");
            int keep = Math.max(1, config.num("backup_keep", 7));
            List<Map<String, Object>> old = jdbc.queryForList("SELECT id, file_name FROM sys_backup WHERE kind='AUTO' ORDER BY id DESC LIMIT 1000 OFFSET " + keep);
            for (Map<String, Object> o : old) {
                try {
                    Files.deleteIfExists(dir().resolve((String) o.get("file_name")));
                } catch (IOException ignored) {
                    // 文件删不掉也要清掉记录，避免列表里留着打不开的备份
                }
                jdbc.update("DELETE FROM sys_backup WHERE id=?", o.get("id"));
            }
        } catch (Exception e) {
            org.slf4j.LoggerFactory.getLogger(BackupService.class).error("自动备份失败", e);
        }
    }

    private static Object val(Object o) {
        if (o == null) return null;
        if (o instanceof byte[] b) return B64 + Base64.getEncoder().encodeToString(b);
        if (o instanceof Timestamp t) return t.toLocalDateTime().format(DT);
        if (o instanceof LocalDateTime t) return t.format(DT);
        if (o instanceof Number || o instanceof Boolean) return o;
        return o.toString();
    }

    public Map<String, Object> backup(String kind, String user) throws Exception {
        synchronized (lock) {
            String name = "backup-" + LocalDateTime.now().format(TS) + "-" + kind.toLowerCase().replace("pre_restore", "pre") + ".json.gz";
            Path p = dir().resolve(name);
            int tables = 0;
            long rows = 0;
            List<String> names = jdbc.queryForList("SELECT table_name FROM information_schema.tables WHERE table_schema=DATABASE() AND table_type='BASE TABLE' ORDER BY table_name", String.class);
            try (Connection c = jdbc.getDataSource().getConnection();
                 Writer w = new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(p)), StandardCharsets.UTF_8))) {
                for (String t : names) {
                    if (SKIP.contains(t)) continue;
                    try (Statement st = c.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)) {
                        st.setFetchSize(Integer.MIN_VALUE);   // MySQL 流式读取，大表不占满内存
                        try (ResultSet rs = st.executeQuery("SELECT * FROM `" + t + "`")) {
                            ResultSetMetaData md = rs.getMetaData();
                            List<String> cols = new ArrayList<>();
                            for (int i = 1; i <= md.getColumnCount(); i++) cols.add(md.getColumnName(i));
                            w.write(mapper.writeValueAsString(Map.of("t", t, "cols", cols)));
                            w.write('\n');
                            while (rs.next()) {
                                List<Object> row = new ArrayList<>(cols.size());
                                for (int i = 1; i <= cols.size(); i++) row.add(val(rs.getObject(i)));
                                w.write(mapper.writeValueAsString(row));
                                w.write('\n');
                                rows++;
                            }
                        }
                    }
                    tables++;
                }
            } catch (Exception e) {
                Files.deleteIfExists(p);
                throw e;
            }
            long size = Files.size(p);
            jdbc.update("INSERT INTO sys_backup (file_name,kind,size_bytes,table_count,row_count,created_by,created_at) VALUES (?,?,?,?,?,?,NOW())", name, kind, size, tables, rows, user);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("fileName", name);
            out.put("tables", tables);
            out.put("rows", rows);
            out.put("sizeBytes", size);
            return out;
        }
    }

    /** 恢复：先自动做一份「恢复前备份」，再在一个事务里清空并导入备份里有的表；任何一步失败整体回滚 */
    public Map<String, Object> restore(String fileName, String user) throws Exception {
        Path p = file(fileName);
        Map<String, Object> pre = backup("PRE_RESTORE", user);
        synchronized (lock) {
            Set<String> existing = new HashSet<>(jdbc.queryForList("SELECT table_name FROM information_schema.tables WHERE table_schema=DATABASE() AND table_type='BASE TABLE'", String.class));
            int tables = 0;
            long rows = 0;
            try (Connection c = jdbc.getDataSource().getConnection()) {
                c.setAutoCommit(false);
                try (Statement st = c.createStatement()) {
                    st.execute("SET FOREIGN_KEY_CHECKS=0");
                }
                try (BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(Files.newInputStream(p)), StandardCharsets.UTF_8))) {
                    String line;
                    PreparedStatement ins = null;
                    int n = 0, batch = 0;
                    while ((line = r.readLine()) != null) {
                        if (line.isEmpty()) continue;
                        if (line.charAt(0) == '{') {
                            if (ins != null) {
                                ins.executeBatch();
                                ins.close();
                                ins = null;
                            }
                            JsonNode h = mapper.readTree(line);
                            String t = h.get("t").asText();
                            if (!t.matches("[A-Za-z0-9_]+") || !existing.contains(t) || SKIP.contains(t)) {
                                ins = null;
                                n = -1;   // 跳过这张表的数据行
                                continue;
                            }
                            List<String> cols = new ArrayList<>();
                            h.get("cols").forEach(x -> cols.add(x.asText()));
                            try (Statement st = c.createStatement()) {
                                st.executeUpdate("DELETE FROM `" + t + "`");
                            }
                            StringBuilder sql = new StringBuilder("INSERT INTO `" + t + "` (");
                            for (int i = 0; i < cols.size(); i++) sql.append(i > 0 ? "," : "").append('`').append(cols.get(i)).append('`');
                            sql.append(") VALUES (").append("?,".repeat(cols.size()), 0, cols.size() * 2 - 1).append(")");
                            ins = c.prepareStatement(sql.toString());
                            n = cols.size();
                            batch = 0;
                            tables++;
                        } else if (ins != null && n > 0) {
                            JsonNode row = mapper.readTree(line);
                            for (int i = 0; i < n; i++) {
                                JsonNode v = row.get(i);
                                if (v == null || v.isNull()) ins.setObject(i + 1, null);
                                else if (v.isBoolean()) ins.setBoolean(i + 1, v.asBoolean());
                                else if (v.isIntegralNumber()) ins.setLong(i + 1, v.asLong());
                                else if (v.isNumber()) ins.setBigDecimal(i + 1, new BigDecimal(v.asText()));
                                else {
                                    String s = v.asText();
                                    if (s.startsWith(B64)) ins.setBytes(i + 1, Base64.getDecoder().decode(s.substring(B64.length())));
                                    else ins.setString(i + 1, s);
                                }
                            }
                            ins.addBatch();
                            rows++;
                            if (++batch >= 500) {
                                ins.executeBatch();
                                batch = 0;
                            }
                        }
                    }
                    if (ins != null) {
                        ins.executeBatch();
                        ins.close();
                    }
                    c.commit();
                } catch (Exception e) {
                    c.rollback();
                    throw new BizException("恢复失败，已回滚，数据保持恢复前的状态：" + e.getMessage());
                } finally {
                    try (Statement st = c.createStatement()) {
                        st.execute("SET FOREIGN_KEY_CHECKS=1");
                    } catch (SQLException ignored) {
                        // 连接即将归还连接池
                    }
                    c.setAutoCommit(true);
                }
            }
            sessions.clear();
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("tables", tables);
            out.put("rows", rows);
            out.put("preRestoreBackup", pre.get("fileName"));
            return out;
        }
    }
}
