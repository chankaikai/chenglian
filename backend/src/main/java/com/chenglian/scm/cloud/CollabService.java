package com.chenglian.scm.cloud;

import com.chenglian.scm.chat.SessionUser;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nexus 共享协同编辑（类似金山文档的「共享填写」）。
 * 表格按单元格合并：客户端只上传改动的单元格，服务端在共享内容里逐格写入并递增版本号，其他人轮询拿到增量；
 * 文档（Word/Markdown/文本）按整篇保存，带版本号检测冲突。链接对所有已登录用户有效，可设为「可编辑」或「仅查看」，owner 可随时取消。
 */
@Service
public class CollabService {

    private final JdbcTemplate db;
    private final CloudService cloud;
    private final NexusService nexus;
    private final ObjectMapper json;
    private final ConcurrentHashMap<Long, Object> locks = new ConcurrentHashMap<>();

    public CollabService(JdbcTemplate db, CloudService cloud, NexusService nexus, ObjectMapper json) {
        this.db = db;
        this.cloud = cloud;
        this.nexus = nexus;
        this.json = json;
    }

    private Object lock(long fileId) { return locks.computeIfAbsent(fileId, k -> new Object()); }

    private Map<String, Object> shareByToken(String token) {
        List<Map<String, Object>> r = db.queryForList("SELECT * FROM nexus_share WHERE token=?", token);
        if (r.isEmpty()) throw new IllegalArgumentException("共享链接不存在或已被取消");
        return r.get(0);
    }

    private static String kindOfExt(String ext) {
        return switch (ext.toLowerCase(Locale.ROOT)) { case "xlsx", "csv" -> "SHEET"; case "docx", "md", "markdown", "txt", "json", "xml", "html", "htm" -> "DOC"; default -> null; };
    }

    // ------------------------------------------------------------ owner：创建 / 查询 / 取消
    @Transactional
    public Map<String, Object> create(SessionUser u, long fileId, String mode, String data) {
        cloud.active(u.id());
        Map<String, Object> f = cloud.fileRow(u.id(), fileId);
        String kind = kindOfExt(String.valueOf(f.get("ext")));
        if (kind == null) throw new IllegalArgumentException("这种格式暂不支持共享编辑，仅支持 Word、Excel、CSV、Markdown 和文本类文件");
        mode = "VIEW".equals(mode) ? "VIEW" : "EDIT";
        List<Map<String, Object>> ex = db.queryForList("SELECT token FROM nexus_share WHERE file_id=?", fileId);
        if (!ex.isEmpty()) {
            db.update("UPDATE nexus_share SET mode=? WHERE file_id=?", mode, fileId);
            return Map.of("token", ex.get(0).get("token"), "mode", mode);
        }
        if (data == null || data.isEmpty()) throw new IllegalArgumentException("共享内容为空");
        if (data.length() > 30_000_000) throw new IllegalArgumentException("内容过大，无法共享编辑");
        String token = UUID.randomUUID().toString().replace("-", "");
        db.update("INSERT INTO nexus_share(token,file_id,owner_id,mode) VALUES(?,?,?,?)", token, fileId, u.id(), mode);
        db.update("INSERT INTO nexus_collab(file_id,kind,data,version,updated_by) VALUES(?,?,?,1,?)", fileId, kind, data, u.realName());
        return Map.of("token", token, "mode", mode);
    }

    public Map<String, Object> byFile(SessionUser u, long fileId) {
        cloud.fileRow(u.id(), fileId);
        List<Map<String, Object>> r = db.queryForList("SELECT token,mode FROM nexus_share WHERE file_id=? AND owner_id=?", fileId, u.id());
        return r.isEmpty() ? Map.of("active", false) : Map.of("active", true, "token", r.get(0).get("token"), "mode", r.get(0).get("mode"));
    }

    /** 取消共享，返回最终内容，由 owner 的客户端写回文件 */
    @Transactional
    public Map<String, Object> cancel(SessionUser u, long fileId) {
        List<Map<String, Object>> s = db.queryForList("SELECT * FROM nexus_share WHERE file_id=? AND owner_id=?", fileId, u.id());
        if (s.isEmpty()) return Map.of("active", false);
        Map<String, Object> d = db.queryForMap("SELECT kind,data,version FROM nexus_collab WHERE file_id=?", fileId);
        db.update("DELETE FROM nexus_share WHERE file_id=?", fileId);
        db.update("DELETE FROM nexus_collab WHERE file_id=?", fileId);
        db.update("DELETE FROM nexus_collab_log WHERE file_id=?", fileId);
        locks.remove(fileId);
        return Map.of("active", false, "kind", d.get("kind"), "data", d.get("data"), "version", d.get("version"));
    }

    // ------------------------------------------------------------ 打开 / 轮询
    public Map<String, Object> open(SessionUser u, String token) {
        Map<String, Object> s = shareByToken(token);
        long fileId = ((Number) s.get("file_id")).longValue();
        Map<String, Object> d = db.queryForMap("SELECT kind,data,version,updated_by FROM nexus_collab WHERE file_id=?", fileId);
        Map<String, Object> f = db.queryForMap("SELECT name,ext FROM cloud_file WHERE id=?", fileId);
        String owner = db.queryForList("SELECT real_name FROM sys_user WHERE id=?", String.class, s.get("owner_id")).stream().findFirst().orElse("");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("fileId", fileId); out.put("name", f.get("name")); out.put("ext", f.get("ext"));
        out.put("kind", d.get("kind")); out.put("data", d.get("data")); out.put("version", d.get("version")); out.put("updatedBy", d.get("updated_by"));
        out.put("mode", s.get("mode")); out.put("ownerName", owner); out.put("isOwner", ((Number) s.get("owner_id")).longValue() == u.id()); 
        return out;
    }

    public Map<String, Object> changes(String token, long since) {
        Map<String, Object> s = shareByToken(token);
        long fileId = ((Number) s.get("file_id")).longValue();
        Map<String, Object> d = db.queryForMap("SELECT kind,version,updated_by FROM nexus_collab WHERE file_id=?", fileId);
        long ver = ((Number) d.get("version")).longValue();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("version", ver); out.put("mode", s.get("mode")); out.put("updatedBy", d.get("updated_by"));
        if ("SHEET".equals(d.get("kind")) && ver > since) {
            List<Map<String, Object>> rows = db.queryForList("SELECT version,user_name userName,patch FROM nexus_collab_log WHERE file_id=? AND version>? ORDER BY version LIMIT 500", fileId, since);
            // 日志不连续（被清理）时让客户端整体重载
            boolean gap = rows.isEmpty() || ((Number) rows.get(0).get("version")).longValue() != since + 1;
            out.put("reload", gap);
            if (!gap) out.put("patches", rows);
        }
        return out;
    }

    // ------------------------------------------------------------ 写入
    private Map<String, Object> editable(String token) {
        Map<String, Object> s = shareByToken(token);
        if (!"EDIT".equals(s.get("mode"))) throw new AccessDeniedException("该共享链接是「仅查看」，不能修改");
        return s;
    }

    /** 表格：cells=[{s:工作表序号,r:行,c:列,t:文本}]，t 为空表示清空 */
    public Map<String, Object> patch(SessionUser u, String token, List<Map<String, Object>> cells) {
        Map<String, Object> s = editable(token);
        long fileId = ((Number) s.get("file_id")).longValue();
        if (cells == null || cells.isEmpty()) throw new IllegalArgumentException("没有修改内容");
        if (cells.size() > 5000) throw new IllegalArgumentException("一次修改的单元格太多");
        synchronized (lock(fileId)) {
            return applyPatch(u, fileId, cells);
        }
    }

    @Transactional
    protected Map<String, Object> applyPatch(SessionUser u, long fileId, List<Map<String, Object>> cells) {
        Map<String, Object> d = db.queryForMap("SELECT kind,data,version FROM nexus_collab WHERE file_id=? FOR UPDATE", fileId);
        if (!"SHEET".equals(d.get("kind"))) throw new IllegalArgumentException("该共享内容不是表格");
        try {
            ArrayNode sheets = (ArrayNode) json.readTree(String.valueOf(d.get("data")));
            for (Map<String, Object> c : cells) {
                int si = ((Number) c.get("s")).intValue(), r = ((Number) c.get("r")).intValue(), col = ((Number) c.get("c")).intValue();
                if (si < 0 || si > 50 || r < 0 || r > 100000 || col < 0 || col > 2000) continue;
                while (sheets.size() <= si) sheets.addObject().put("name", "Sheet" + (sheets.size() + 1)).putObject("rows");
                ObjectNode sh = (ObjectNode) sheets.get(si);
                ObjectNode rows = sh.has("rows") && sh.get("rows").isObject() ? (ObjectNode) sh.get("rows") : sh.putObject("rows");
                String text = c.get("t") == null ? "" : String.valueOf(c.get("t"));
                if (text.length() > 5000) text = text.substring(0, 5000);
                if (text.isEmpty()) {
                    JsonNode row = rows.get(String.valueOf(r));
                    if (row != null && row.has("cells")) ((ObjectNode) row.get("cells")).remove(String.valueOf(col));
                } else {
                    ObjectNode row = rows.has(String.valueOf(r)) ? (ObjectNode) rows.get(String.valueOf(r)) : rows.putObject(String.valueOf(r));
                    ObjectNode cs = row.has("cells") ? (ObjectNode) row.get("cells") : row.putObject("cells");
                    ObjectNode cell = cs.has(String.valueOf(col)) ? (ObjectNode) cs.get(String.valueOf(col)) : cs.putObject(String.valueOf(col));
                    cell.put("text", text);
                }
            }
            long ver = ((Number) d.get("version")).longValue() + 1;
            db.update("UPDATE nexus_collab SET data=?,version=?,updated_by=?,updated_at=NOW() WHERE file_id=?", json.writeValueAsString(sheets), ver, u.realName(), fileId);
            db.update("INSERT INTO nexus_collab_log(file_id,version,user_name,patch) VALUES(?,?,?,?)", fileId, ver, u.realName(), json.writeValueAsString(cells));
            db.update("DELETE FROM nexus_collab_log WHERE file_id=? AND version<=?", fileId, ver - 1000);
            return Map.of("version", ver);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("共享内容已损坏，请让创建者重新共享", e);
        }
    }

    /** 文档：整篇保存；baseVersion 与服务端不一致且没有 force 时返回 conflict，由用户选择覆盖或加载对方的版本 */
    public Map<String, Object> saveDoc(SessionUser u, String token, String content, long baseVersion, boolean force) {
        Map<String, Object> s = editable(token);
        long fileId = ((Number) s.get("file_id")).longValue();
        if (content == null || content.length() > 30_000_000) throw new IllegalArgumentException("内容为空或过大");
        synchronized (lock(fileId)) {
            Map<String, Object> d = db.queryForMap("SELECT kind,version,updated_by FROM nexus_collab WHERE file_id=?", fileId);
            if (!"DOC".equals(d.get("kind"))) throw new IllegalArgumentException("该共享内容不是文档");
            long ver = ((Number) d.get("version")).longValue();
            if (ver != baseVersion && !force) return Map.of("conflict", true, "version", ver, "updatedBy", String.valueOf(d.get("updated_by")));
            db.update("UPDATE nexus_collab SET data=?,version=?,updated_by=?,updated_at=NOW() WHERE file_id=?", content, ver + 1, u.realName(), fileId);
            return Map.of("conflict", false, "version", ver + 1);
        }
    }
}
