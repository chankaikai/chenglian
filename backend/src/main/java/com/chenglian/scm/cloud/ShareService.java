package com.chenglian.scm.cloud;

import com.chenglian.scm.common.Times;
import com.chenglian.scm.chat.ChatService;
import com.chenglian.scm.chat.SessionUser;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.*;

/** 云上云分享链接：分享单个文件或整个文件夹，登录用户凭链接（和可选提取码）查看、下载或保存到自己的云上云。 */
@Service
public class ShareService {

    private final JdbcTemplate db;
    private final CloudService cloud;
    private final ChatService files;
    private static final SecureRandom RND = new SecureRandom();

    public ShareService(JdbcTemplate db, CloudService cloud, ChatService files) {
        this.db = db; this.cloud = cloud; this.files = files;
    }

    private static long num(Object o) { return ((Number) o).longValue(); }

    // ------------------------------------------------------------ 创建者
    @Transactional
    public Map<String, Object> create(SessionUser u, String kind, long targetId, int days, String pwd) {
        cloud.active(u.id());
        kind = "FOLDER".equals(kind) ? "FOLDER" : "FILE";
        String name;
        if ("FOLDER".equals(kind)) name = String.valueOf(cloud.folder(u.id(), targetId).get("name"));
        else {
            Map<String, Object> f = cloud.fileRow(u.id(), targetId);
            if (f.get("folder_id") != null && num(f.get("folder_id")) == -1) throw new IllegalArgumentException("回收站里的文件不能分享");
            name = String.valueOf(f.get("name"));
        }
        if (pwd != null) { pwd = pwd.trim(); if (pwd.isEmpty()) pwd = null; else if (!pwd.matches("[A-Za-z0-9]{4,8}")) throw new IllegalArgumentException("提取码为 4~8 位字母或数字"); }
        if (days < 0 || days > 365) throw new IllegalArgumentException("有效期最长 365 天（0 表示永久）");
        Integer cnt = db.queryForObject("SELECT COUNT(*) FROM cloud_share WHERE owner_id=?", Integer.class, u.id());
        if (cnt != null && cnt >= 200) throw new IllegalArgumentException("分享链接最多 200 个，请先取消不用的");
        byte[] b = new byte[16]; RND.nextBytes(b);
        StringBuilder sb = new StringBuilder(); for (byte x : b) sb.append(String.format("%02x", x));
        String token = sb.toString();
        db.update("INSERT INTO cloud_share(token,owner_id,kind,target_id,pwd,expire_at) VALUES(?,?,?,?,?,?)", token, u.id(), kind, targetId, pwd,
                days == 0 ? null : new java.sql.Timestamp(System.currentTimeMillis() + days * 86_400_000L));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("token", token); out.put("name", name); out.put("pwd", pwd); out.put("days", days);
        return out;
    }

    public List<Map<String, Object>> mine(SessionUser u) {
        List<Map<String, Object>> rows = db.queryForList("SELECT id,token,kind,target_id targetId,pwd,expire_at expireAt,views,saves,created_at createdAt,(expire_at IS NOT NULL AND expire_at<NOW()) expired FROM cloud_share WHERE owner_id=? ORDER BY id DESC", u.id());
        for (Map<String, Object> r : rows) {
            String sql = "FOLDER".equals(r.get("kind")) ? "SELECT name FROM cloud_folder WHERE id=? AND user_id=?" : "SELECT name FROM cloud_file WHERE id=? AND user_id=?";
            List<String> n = db.queryForList(sql, String.class, r.get("targetId"), u.id());
            r.put("name", n.isEmpty() ? "（已删除）" : n.get(0));
        }
        return rows;
    }

    public void cancel(SessionUser u, long id) {
        if (db.update("DELETE FROM cloud_share WHERE id=? AND owner_id=?", id, u.id()) == 0) throw new IllegalArgumentException("分享不存在");
    }

    // ------------------------------------------------------------ 访问者
    private Map<String, Object> load(String token, String pwd) {
        List<Map<String, Object>> r = db.queryForList("SELECT * FROM cloud_share WHERE token=?", token);
        if (r.isEmpty()) throw new IllegalArgumentException("分享链接不存在或已被取消");
        Map<String, Object> s = r.get(0);
        if (s.get("expire_at") != null && Times.millis(s.get("expire_at")) < System.currentTimeMillis()) throw new IllegalArgumentException("分享链接已过期");
        Integer ok = db.queryForObject("SELECT COUNT(*) FROM sys_user WHERE id=? AND status=1", Integer.class, s.get("owner_id"));
        if (ok == null || ok == 0) throw new IllegalArgumentException("分享者账号已停用，链接失效");
        if (s.get("pwd") != null && !String.valueOf(s.get("pwd")).equalsIgnoreCase(pwd == null ? "" : pwd.trim())) {
            throw new NeedPwd(pwd == null || pwd.isBlank());
        }
        return s;
    }

    /** 需要提取码（未填或填错） */
    public static class NeedPwd extends RuntimeException { public final boolean empty; NeedPwd(boolean e) { super(e ? "请输入提取码" : "提取码错误"); empty = e; } }

    private boolean inTree(long owner, long root, Long folder) {
        Long cur = folder; int guard = 0;
        while (cur != null && guard++ < 30) {
            if (cur == root) return true;
            List<Long> p = db.queryForList("SELECT parent_id FROM cloud_folder WHERE id=? AND user_id=?", Long.class, cur, owner);
            cur = p.isEmpty() ? null : p.get(0);
        }
        return false;
    }

    /** 概要（不需要提取码，用于显示输入框）。 */
    public Map<String, Object> brief(String token) {
        try {
            Map<String, Object> s = load(token, null);
            return Map.of("needPwd", false, "kind", s.get("kind"));
        } catch (NeedPwd e) {
            Map<String, Object> s = db.queryForMap("SELECT s.kind,u.real_name ownerName FROM cloud_share s JOIN sys_user u ON u.id=s.owner_id WHERE s.token=?", token);
            return Map.of("needPwd", true, "kind", s.get("kind"), "ownerName", s.get("ownerName"));
        }
    }

    @Transactional
    public Map<String, Object> info(String token, String pwd, Long folderId) {
        Map<String, Object> s = load(token, pwd);
        long owner = num(s.get("owner_id")), target = num(s.get("target_id"));
        String ownerName = db.queryForObject("SELECT real_name FROM sys_user WHERE id=?", String.class, owner);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kind", s.get("kind")); out.put("ownerName", ownerName); out.put("expireAt", s.get("expire_at"));
        if (folderId == null) db.update("UPDATE cloud_share SET views=views+1 WHERE id=?", s.get("id"));
        if ("FILE".equals(s.get("kind"))) {
            List<Map<String, Object>> f = db.queryForList("SELECT id,name,ext,size_bytes size FROM cloud_file WHERE id=? AND user_id=? AND (folder_id IS NULL OR folder_id<>-1)", target, owner);
            if (f.isEmpty()) throw new IllegalArgumentException("分享的文件已被删除");
            out.put("name", f.get(0).get("name")); out.put("files", f);
            return out;
        }
        List<Map<String, Object>> root = db.queryForList("SELECT id,name FROM cloud_folder WHERE id=? AND user_id=?", target, owner);
        if (root.isEmpty()) throw new IllegalArgumentException("分享的文件夹已被删除");
        long cur = folderId == null ? target : folderId;
        if (!inTree(owner, target, cur)) throw new AccessDeniedException("不在分享范围内");
        List<Map<String, Object>> crumbs = new ArrayList<>();
        Long c = cur; int g = 0;
        while (c != null && g++ < 30) {
            Map<String, Object> row = db.queryForMap("SELECT id,parent_id,name FROM cloud_folder WHERE id=? AND user_id=?", c, owner);
            crumbs.add(0, Map.of("id", row.get("id"), "name", row.get("name")));
            if (num(row.get("id")) == target) break;
            c = row.get("parent_id") == null ? null : num(row.get("parent_id"));
        }
        out.put("name", root.get(0).get("name")); out.put("crumbs", crumbs); out.put("current", cur);
        out.put("folders", db.queryForList("SELECT id,name FROM cloud_folder WHERE user_id=? AND parent_id=? ORDER BY name", owner, cur));
        out.put("files", db.queryForList("SELECT id,name,ext,size_bytes size,created_at createdAt FROM cloud_file WHERE user_id=? AND folder_id=? ORDER BY name", owner, cur));
        return out;
    }

    private Map<String, Object> accessibleFile(Map<String, Object> s, long fileId) {
        long owner = num(s.get("owner_id")), target = num(s.get("target_id"));
        List<Map<String, Object>> r = db.queryForList("SELECT id,folder_id,name,ext,size_bytes,chat_file_id,source_conv_id FROM cloud_file WHERE id=? AND user_id=?", fileId, owner);
        if (r.isEmpty()) throw new IllegalArgumentException("文件不存在");
        Map<String, Object> f = r.get(0);
        Long folder = f.get("folder_id") == null ? null : num(f.get("folder_id"));
        if (folder != null && folder == -1) throw new IllegalArgumentException("文件不存在");
        boolean ok = "FILE".equals(s.get("kind")) ? fileId == target : inTree(owner, target, folder);
        if (!ok) throw new AccessDeniedException("不在分享范围内");
        return f;
    }

    public ChatService.Download download(String token, String pwd, long fileId) throws IOException {
        Map<String, Object> f = accessibleFile(load(token, pwd), fileId);
        return files.readStored(num(f.get("chat_file_id")), String.valueOf(f.get("name")));
    }

    /** 保存到自己的云上云：fileIds 为空时保存整个分享（文件夹则连同目录结构）。 */
    @Transactional
    public Map<String, Object> save(SessionUser u, String token, String pwd, List<Long> fileIds, Long targetFolder) {
        cloud.active(u.id());
        Map<String, Object> s = load(token, pwd);
        long owner = num(s.get("owner_id")), target = num(s.get("target_id"));
        if (targetFolder != null) cloud.folder(u.id(), targetFolder);
        List<Map<String, Object>> plan = new ArrayList<>();   // {file, destKey}
        Map<Long, Long> folderMap = new HashMap<>();
        long total = 0;
        if (fileIds != null && !fileIds.isEmpty()) {
            for (Long id : fileIds) { Map<String, Object> f = accessibleFile(s, id); plan.add(Map.of("f", f, "src", -2L)); total += num(f.get("size_bytes")); }
        } else if ("FILE".equals(s.get("kind"))) {
            Map<String, Object> f = accessibleFile(s, target); plan.add(Map.of("f", f, "src", -2L)); total += num(f.get("size_bytes"));
        } else {
            for (Long fid : cloud.descendants(owner, target)) {
                for (Map<String, Object> f : db.queryForList("SELECT id,folder_id,name,ext,size_bytes,chat_file_id,source_conv_id FROM cloud_file WHERE user_id=? AND folder_id=?", owner, fid)) {
                    plan.add(Map.of("f", f, "src", fid)); total += num(f.get("size_bytes"));
                }
            }
        }
        if (plan.size() > 5000) throw new IllegalArgumentException("文件数量过多，请分批保存");
        cloud.ensureRoom(u.id(), total);
        boolean wholeFolder = "FOLDER".equals(s.get("kind")) && (fileIds == null || fileIds.isEmpty());
        if (wholeFolder) buildFolders(u.id(), owner, target, targetFolder, folderMap);
        int n = 0;
        for (Map<String, Object> p : plan) {
            @SuppressWarnings("unchecked") Map<String, Object> f = (Map<String, Object>) p.get("f");
            long src = (Long) p.get("src");
            Long dest = wholeFolder ? folderMap.get(src) : targetFolder;
            String name = cloud.uniqueFileName(u.id(), dest, String.valueOf(f.get("name")));
            files.retain(num(f.get("chat_file_id")));
            db.update("INSERT INTO cloud_file(user_id,folder_id,name,ext,size_bytes,chat_file_id) VALUES(?,?,?,?,?,?)", u.id(), dest, name, f.get("ext"), f.get("size_bytes"), f.get("chat_file_id"));
            n++;
        }
        db.update("UPDATE cloud_share SET saves=saves+1 WHERE id=?", s.get("id"));
        return Map.of("saved", n);
    }

    private void buildFolders(long me, long owner, long root, Long parent, Map<Long, Long> map) {
        Map<Long, List<Map<String, Object>>> kids = new HashMap<>();
        for (Map<String, Object> f : db.queryForList("SELECT id,parent_id,name FROM cloud_folder WHERE user_id=? AND parent_id IS NOT NULL ORDER BY name", owner))
            kids.computeIfAbsent(num(f.get("parent_id")), k -> new ArrayList<>()).add(f);
        String rootName = db.queryForObject("SELECT name FROM cloud_folder WHERE id=? AND user_id=?", String.class, root, owner);
        Deque<Long> q = new ArrayDeque<>();
        long rid = mk(me, parent, rootName); map.put(root, rid); q.add(root);
        while (!q.isEmpty()) {
            long cur = q.poll();
            for (Map<String, Object> k : kids.getOrDefault(cur, List.of())) {
                long id = num(k.get("id")); map.put(id, mk(me, map.get(cur), String.valueOf(k.get("name")))); q.add(id);
            }
        }
    }

    private long mk(long me, Long parent, String name) {
        String n = name; int i = 0;
        while (cloud.folderNameTaken(me, parent, n, null)) { i++; n = name + " (" + i + ")"; if (i > 999) throw new IllegalArgumentException("同名文件夹过多"); }
        db.update("INSERT INTO cloud_folder(user_id,parent_id,name) VALUES(?,?,?)", me, parent, n);
        return db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }
}
