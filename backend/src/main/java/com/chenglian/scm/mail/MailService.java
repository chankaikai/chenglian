package com.chenglian.scm.mail;

import com.chenglian.scm.chat.ChatGroups;
import com.chenglian.scm.chat.ChatService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.*;

/**
 * 站内信（邮件）。
 * - 每个收件人一个会话，回复只在发件人与该收件人之间，信件与回复按会话聚合；
 * - 管理员可群发：全系统 / 指定部门（含下级）/ 指定人员；其他人可写给系统内任何人；
 * - 总经理只与主管、经理互通邮件（总经理发出、发给总经理都只限主管/经理；管理员不受限）；
 * - 附件：图片/视频 ≤50MB，pdf/Word/Excel/PowerPoint/txt/zip ≤100MB，每封（每条回复）最多 9 个，文件内容走去重存储。
 */
@Service
public class MailService {

    static final int MAX_ATTACH = 9;
    static final long MB = 1024L * 1024;
    static final Set<String> MEDIA = Set.of("jpg", "jpeg", "png", "gif", "webp", "bmp", "mp4", "mov", "avi", "mkv", "webm");
    static final Set<String> DOCS = Set.of("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "zip");
    static final Set<String> IMAGES = Set.of("jpg", "jpeg", "png", "gif", "webp", "bmp");
    static final int MAX_RECIPIENTS = 50;

    private final JdbcTemplate db;
    private final ChatService files;
    private final ChatGroups groups;

    public MailService(JdbcTemplate db, ChatService files, ChatGroups groups) {
        this.db = db;
        this.files = files;
        this.groups = groups;
    }

    public record Me(long id, String username, String realName, boolean admin) {}

    private long insert(String sql, Object... args) {
        KeyHolder kh = new GeneratedKeyHolder();
        db.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
            return ps;
        }, kh);
        return kh.getKey().longValue();
    }

    // ------------------------------------------------------------ 角色规则
    private boolean isGm(long userId) {
        List<String> roles = db.queryForList("SELECT r.code FROM sys_user_role ur JOIN sys_role r ON r.id=ur.role_id WHERE ur.user_id=?", String.class, userId);
        return false;
    }

    /** 总经理只与主管、经理（职级 2、3）互通；管理员与其他人之间不受限 */
    private void checkPair(long a, long b) {
        boolean ga = isGm(a), gb = isGm(b);
        if (!ga && !gb) return;
        long other = ga ? b : a;
        int t = groups.tier(other);
        if (t < 2 || t > 3) {
            if (db.queryForObject("SELECT COUNT(*) FROM sys_user_role ur JOIN sys_role r ON r.id=ur.role_id WHERE ur.user_id=? AND r.code='ADMIN'", Integer.class, other) > 0) return;
            throw new AccessDeniedException("总经理只能与主管、经理互发站内信");
        }
    }

    private Map<String, Object> user(long id) {
        List<Map<String, Object>> r = db.queryForList("SELECT u.id,u.username,u.real_name realName,u.emp_no empNo,u.status,d.name deptName FROM sys_user u LEFT JOIN sys_dept d ON d.id=u.dept_id WHERE u.id=? AND u.deleted=0", id);
        if (r.isEmpty()) throw new IllegalArgumentException("用户不存在");
        return r.get(0);
    }

    // ------------------------------------------------------------ 收件人选择
    public List<Map<String, Object>> users(Me me, String keyword) {
        String k = "%" + (keyword == null ? "" : keyword.trim()) + "%";
        List<Map<String, Object>> rows = db.queryForList("SELECT u.id,u.real_name realName,u.emp_no empNo,d.name deptName FROM sys_user u LEFT JOIN sys_dept d ON d.id=u.dept_id "
                + "WHERE u.status=1 AND u.deleted=0 AND u.id<>? AND (u.real_name LIKE ? OR u.emp_no LIKE ? OR u.username LIKE ?) ORDER BY d.id, u.id LIMIT 60", me.id(), k, k, k);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            try { checkPair(me.id(), ((Number) r.get("id")).longValue()); out.add(r); } catch (AccessDeniedException e) { /* 不在可选范围 */ }
        }
        return out;
    }

    public List<Map<String, Object>> depts() {
        return db.queryForList("SELECT id,parent_id parentId,name FROM sys_dept WHERE deleted=0 AND parent_id<>0 ORDER BY id");
    }

    private Set<Long> deptTree(Collection<Long> roots) {
        Set<Long> out = new LinkedHashSet<>();
        Deque<Long> q = new ArrayDeque<>(roots);
        while (!q.isEmpty()) {
            long c = q.poll();
            if (!out.add(c)) continue;
            q.addAll(db.queryForList("SELECT id FROM sys_dept WHERE parent_id=? AND deleted=0", Long.class, c));
        }
        return out;
    }

    // ------------------------------------------------------------ 附件
    public Map<String, Object> upload(Me me, MultipartFile file) throws IOException {
        String name = file.getOriginalFilename() == null ? "附件" : file.getOriginalFilename().replaceAll("[\\\\/]", "_");
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
        long size = file.getSize();
        if (size <= 0) throw new IllegalArgumentException("文件是空的");
        if (MEDIA.contains(ext)) { if (size > 50 * MB) throw new IllegalArgumentException("图片和视频不能超过 50MB"); }
        else if (DOCS.contains(ext)) { if (size > 100 * MB) throw new IllegalArgumentException("文档类附件不能超过 100MB"); }
        else throw new IllegalArgumentException("不支持的附件格式，仅支持图片、视频、pdf、Word、Excel、PowerPoint、txt、zip");
        Integer pending = db.queryForObject("SELECT COUNT(*) FROM mail_attachment WHERE uploader_id=? AND message_id IS NULL", Integer.class, me.id());
        if (pending != null && pending >= MAX_ATTACH) throw new IllegalArgumentException("每封邮件最多 " + MAX_ATTACH + " 个附件");
        long fid = files.storeRaw(file.getBytes(), ext);
        long id = insert("INSERT INTO mail_attachment(message_id,uploader_id,name,ext,size_bytes,chat_file_id,created_at) VALUES(NULL,?,?,?,?,?,NOW())", me.id(), name, ext, size, fid);
        return Map.of("id", id, "name", name, "ext", ext, "size", size);
    }

    /** Nexus「发送到站内信」：把云上云文件加入我的待发附件（按同样的格式与大小规则校验，不重复占用磁盘） */
    @Transactional
    public Map<String, Object> addPending(Me me, String name, String ext, long size, long chatFileId) {
        ext = ext == null ? "" : ext.toLowerCase(Locale.ROOT);
        if (MEDIA.contains(ext)) { if (size > 50 * MB) throw new IllegalArgumentException("「" + name + "」超过 50MB，不能作为邮件附件"); }
        else if (DOCS.contains(ext)) { if (size > 100 * MB) throw new IllegalArgumentException("「" + name + "」超过 100MB，不能作为邮件附件"); }
        else throw new IllegalArgumentException("「" + name + "」的格式不支持作为邮件附件（可先打包成 zip）");
        Integer pending = db.queryForObject("SELECT COUNT(*) FROM mail_attachment WHERE uploader_id=? AND message_id IS NULL", Integer.class, me.id());
        if (pending != null && pending >= MAX_ATTACH) throw new IllegalArgumentException("每封邮件最多 " + MAX_ATTACH + " 个附件");
        files.retain(chatFileId);
        long id = insert("INSERT INTO mail_attachment(message_id,uploader_id,name,ext,size_bytes,chat_file_id,created_at) VALUES(NULL,?,?,?,?,?,NOW())", me.id(), name, ext, size, chatFileId);
        return Map.of("id", id, "name", name, "ext", ext, "size", size);
    }

    public List<Map<String, Object>> pending(Me me) {
        return db.queryForList("SELECT id,name,ext,size_bytes size FROM mail_attachment WHERE uploader_id=? AND message_id IS NULL ORDER BY id", me.id());
    }

    @Transactional
    public void removePending(Me me, long attachmentId) {
        List<Long> f = db.queryForList("SELECT chat_file_id FROM mail_attachment WHERE id=? AND uploader_id=? AND message_id IS NULL", Long.class, attachmentId, me.id());
        if (f.isEmpty()) return;
        db.update("DELETE FROM mail_attachment WHERE id=?", attachmentId);
        files.releaseFile(f.get(0));
    }

    @Scheduled(initialDelay = 240000, fixedDelay = 3600000)
    public void cleanPending() {
        try {
            for (Map<String, Object> r : db.queryForList("SELECT id,chat_file_id FROM mail_attachment WHERE message_id IS NULL AND created_at < DATE_SUB(NOW(), INTERVAL 1 DAY)")) {
                db.update("DELETE FROM mail_attachment WHERE id=?", r.get("id"));
                files.releaseFile(((Number) r.get("chat_file_id")).longValue());
            }
        } catch (RuntimeException e) { /* 下一轮再试 */ }
    }

    /** 把待发附件复制到每条消息上（每份各占一次引用），返回模板行 */
    private List<Map<String, Object>> pendingOf(Me me, List<Long> ids) {
        if (ids.size() > MAX_ATTACH) throw new IllegalArgumentException("每封邮件最多 " + MAX_ATTACH + " 个附件");
        List<Map<String, Object>> out = new ArrayList<>();
        for (Long id : new LinkedHashSet<>(ids)) {
            List<Map<String, Object>> r = db.queryForList("SELECT id,name,ext,size_bytes,chat_file_id FROM mail_attachment WHERE id=? AND uploader_id=? AND message_id IS NULL", id, me.id());
            if (r.isEmpty()) throw new IllegalArgumentException("附件已失效，请重新上传");
            out.add(r.get(0));
        }
        return out;
    }

    private void attach(long messageId, long uploader, List<Map<String, Object>> tpl) {
        for (Map<String, Object> a : tpl) {
            long fid = ((Number) a.get("chat_file_id")).longValue();
            files.retain(fid);
            db.update("INSERT INTO mail_attachment(message_id,uploader_id,name,ext,size_bytes,chat_file_id,created_at) VALUES(?,?,?,?,?,?,NOW())", messageId, uploader, a.get("name"), a.get("ext"), a.get("size_bytes"), fid);
        }
    }

    private void dropTemplates(List<Map<String, Object>> tpl) {
        for (Map<String, Object> a : tpl) {
            db.update("DELETE FROM mail_attachment WHERE id=?", a.get("id"));
            files.releaseFile(((Number) a.get("chat_file_id")).longValue());
        }
    }

    // ------------------------------------------------------------ 发信
    /** scope：USERS 指定人员 / DEPT 指定部门（含下级，仅管理员）/ ALL 全系统（仅管理员） */
    @Transactional
    public Map<String, Object> send(Me me, String scope, List<Long> userIds, List<Long> deptIds, String subject, String body, List<Long> attachmentIds) {
        subject = subject == null ? "" : subject.trim();
        body = body == null ? "" : body.trim();
        if (subject.isEmpty()) subject = "(无主题)";
        if (subject.length() > 200) throw new IllegalArgumentException("主题不能超过 200 个字");
        if (body.isEmpty()) throw new IllegalArgumentException("正文不能为空");
        if (body.length() > 20000) throw new IllegalArgumentException("正文不能超过 20000 个字");
        scope = scope == null ? "USERS" : scope;
        Set<Long> to = new LinkedHashSet<>();
        boolean broadcast = !"USERS".equals(scope);
        if ("ALL".equals(scope)) {
            if (!me.admin()) throw new AccessDeniedException("只有管理员可以群发给全系统");
            to.addAll(db.queryForList("SELECT id FROM sys_user WHERE status=1 AND deleted=0", Long.class));
        } else if ("DEPT".equals(scope)) {
            if (!me.admin()) throw new AccessDeniedException("只有管理员可以按部门群发");
            if (deptIds == null || deptIds.isEmpty()) throw new IllegalArgumentException("请选择部门");
            for (Long d : deptTree(deptIds)) to.addAll(db.queryForList("SELECT id FROM sys_user WHERE status=1 AND deleted=0 AND dept_id=?", Long.class, d));
        } else {
            if (userIds == null || userIds.isEmpty()) throw new IllegalArgumentException("请选择收件人");
            if (userIds.size() > MAX_RECIPIENTS && !me.admin()) throw new IllegalArgumentException("一封邮件最多发给 " + MAX_RECIPIENTS + " 个人");
            for (Long u : userIds) {
                Integer ok = db.queryForObject("SELECT COUNT(*) FROM sys_user WHERE id=? AND status=1 AND deleted=0", Integer.class, u);
                if (ok == null || ok == 0) throw new IllegalArgumentException("有收件人已不可用，请重新选择");
                to.add(u);
            }
        }
        to.remove(me.id());
        if (to.isEmpty()) throw new IllegalArgumentException("没有可发送的收件人");
        if (!broadcast) for (Long u : to) checkPair(me.id(), u);
        else to.removeIf(u -> { try { checkPair(me.id(), u); return false; } catch (AccessDeniedException e) { return true; } });
        if (to.isEmpty()) throw new IllegalArgumentException("没有可发送的收件人");

        List<Map<String, Object>> tpl = pendingOf(me, attachmentIds == null ? List.of() : attachmentIds);
        String batch = UUID.randomUUID().toString().replace("-", "");
        for (Long r : to) {
            long tid = insert("INSERT INTO mail_thread(batch_id,subject,kind,sender_id,recipient_id,created_at,last_at,recipient_unread) VALUES(?,?,?,?,?,NOW(),NOW(),1)", batch, subject, broadcast ? "BROADCAST" : "MAIL", me.id(), r);
            long mid = insert("INSERT INTO mail_message(thread_id,sender_id,body,created_at) VALUES(?,?,?,NOW())", tid, me.id(), body);
            attach(mid, me.id(), tpl);
        }
        dropTemplates(tpl);
        return Map.of("batchId", batch, "recipients", to.size());
    }

    // ------------------------------------------------------------ 列表
    public Map<String, Object> list(Me me, String box, String keyword, int page, int size) {
        size = Math.max(1, Math.min(size, 50));
        page = Math.max(1, page);
        String k = "%" + (keyword == null ? "" : keyword.trim()) + "%";
        Map<String, Object> out = new LinkedHashMap<>();
        if ("sent".equals(box)) {
            List<Map<String, Object>> rows = db.queryForList("SELECT t.batch_id batchId, MIN(t.id) firstThreadId, MAX(t.subject) subject, MAX(t.kind) kind, MIN(t.created_at) createdAt, COUNT(*) recipientCount, "
                    + "SUM(CASE WHEN t.recipient_unread=0 THEN 1 ELSE 0 END) readCount, SUM(CASE WHEN t.reply_count>0 THEN 1 ELSE 0 END) repliedCount, SUM(t.sender_unread) unread, "
                    + "SUBSTRING_INDEX(GROUP_CONCAT(u.real_name ORDER BY t.id SEPARATOR '、'),'、',3) names "
                    + "FROM mail_thread t JOIN sys_user u ON u.id=t.recipient_id WHERE t.sender_id=? AND t.sender_del=0 AND (t.subject LIKE ?) GROUP BY t.batch_id ORDER BY MIN(t.created_at) DESC LIMIT ? OFFSET ?", me.id(), k, size, (page - 1) * size);
            Integer total = db.queryForObject("SELECT COUNT(DISTINCT batch_id) FROM mail_thread WHERE sender_id=? AND sender_del=0 AND subject LIKE ?", Integer.class, me.id(), k);
            out.put("items", rows);
            out.put("total", total);
            return out;
        }
        String where = "((t.recipient_id=? AND t.recipient_del=0) OR (t.sender_id=? AND t.sender_del=0 AND t.reply_count>0)) AND (t.subject LIKE ? OR us.real_name LIKE ? OR ur.real_name LIKE ?)";
        if ("star".equals(box)) where += " AND ((t.recipient_id=? AND t.recipient_star=1) OR (t.sender_id=? AND t.sender_star=1))";
        List<Object> a = new ArrayList<>(List.of(me.id(), me.id(), k, k, k));
        if ("star".equals(box)) { a.add(me.id()); a.add(me.id()); }
        String base = "FROM mail_thread t JOIN sys_user us ON us.id=t.sender_id JOIN sys_user ur ON ur.id=t.recipient_id WHERE " + where;
        Integer total = db.queryForObject("SELECT COUNT(*) " + base, Integer.class, a.toArray());
        List<Object> a2 = new ArrayList<>(a);
        a2.add(size); a2.add((page - 1) * size);
        List<Map<String, Object>> rows = db.queryForList("SELECT t.id,t.subject,t.kind,t.last_at lastAt,t.sender_id senderId,t.recipient_id recipientId,us.real_name senderName,ur.real_name recipientName,"
                + "t.sender_unread,t.recipient_unread,t.sender_star,t.recipient_star,"
                + "(SELECT m.body FROM mail_message m WHERE m.thread_id=t.id ORDER BY m.id DESC LIMIT 1) snippet,"
                + "(SELECT COUNT(*) FROM mail_attachment x JOIN mail_message m ON m.id=x.message_id WHERE m.thread_id=t.id) attachCount "
                + base + " ORDER BY t.last_at DESC LIMIT ? OFFSET ?", a2.toArray());
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            boolean iAmRecipient = ((Number) r.get("recipientId")).longValue() == me.id();
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("id", r.get("id")); o.put("subject", r.get("subject")); o.put("kind", r.get("kind")); o.put("lastAt", r.get("lastAt"));
            o.put("peerName", iAmRecipient ? r.get("senderName") : r.get("recipientName"));
            o.put("unread", ((Number) r.get(iAmRecipient ? "recipient_unread" : "sender_unread")).intValue());
            o.put("star", ((Number) r.get(iAmRecipient ? "recipient_star" : "sender_star")).intValue() == 1);
            String sn = String.valueOf(r.get("snippet"));
            o.put("snippet", sn.length() > 80 ? sn.substring(0, 80) + "…" : sn);
            o.put("attachCount", r.get("attachCount"));
            items.add(o);
        }
        out.put("items", items);
        out.put("total", total);
        return out;
    }

    public long unread(Me me) {
        Long a = db.queryForObject("SELECT COALESCE(SUM(recipient_unread),0) FROM mail_thread WHERE recipient_id=? AND recipient_del=0", Long.class, me.id());
        Long b = db.queryForObject("SELECT COALESCE(SUM(sender_unread),0) FROM mail_thread WHERE sender_id=? AND sender_del=0", Long.class, me.id());
        return (a == null ? 0 : a) + (b == null ? 0 : b);
    }

    // ------------------------------------------------------------ 会话
    private Map<String, Object> threadOf(Me me, long id) {
        List<Map<String, Object>> r = db.queryForList("SELECT * FROM mail_thread WHERE id=?", id);
        if (r.isEmpty()) throw new IllegalArgumentException("邮件不存在");
        Map<String, Object> t = r.get(0);
        long s = ((Number) t.get("sender_id")).longValue(), rc = ((Number) t.get("recipient_id")).longValue();
        if (me.id() != s && me.id() != rc) throw new AccessDeniedException("无权查看这封邮件");
        return t;
    }

    @Transactional
    public Map<String, Object> thread(Me me, long id) {
        Map<String, Object> t = threadOf(me, id);
        boolean iAmRecipient = ((Number) t.get("recipient_id")).longValue() == me.id();
        db.update("UPDATE mail_thread SET " + (iAmRecipient ? "recipient_unread" : "sender_unread") + "=0 WHERE id=?", id);
        List<Map<String, Object>> msgs = db.queryForList("SELECT m.id,m.sender_id senderId,u.real_name senderName,m.body,m.created_at createdAt FROM mail_message m JOIN sys_user u ON u.id=m.sender_id WHERE m.thread_id=? ORDER BY m.id", id);
        for (Map<String, Object> m : msgs) {
            m.put("mine", ((Number) m.get("senderId")).longValue() == me.id());
            m.put("attachments", db.queryForList("SELECT id,name,ext,size_bytes size FROM mail_attachment WHERE message_id=? ORDER BY id", m.get("id")));
        }
        long peer = iAmRecipient ? ((Number) t.get("sender_id")).longValue() : ((Number) t.get("recipient_id")).longValue();
        Map<String, Object> p = user(peer);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("subject", t.get("subject"));
        out.put("kind", t.get("kind"));
        out.put("peerId", peer);
        out.put("peerName", p.get("realName"));
        out.put("peerDept", p.get("deptName"));
        out.put("peerActive", ((Number) p.get("status")).intValue() == 1);
        out.put("star", ((Number) t.get(iAmRecipient ? "recipient_star" : "sender_star")).intValue() == 1);
        out.put("messages", msgs);
        return out;
    }

    @Transactional
    public Map<String, Object> reply(Me me, long threadId, String body, List<Long> attachmentIds) {
        Map<String, Object> t = threadOf(me, threadId);
        body = body == null ? "" : body.trim();
        if (body.isEmpty()) throw new IllegalArgumentException("回复内容不能为空");
        if (body.length() > 20000) throw new IllegalArgumentException("回复不能超过 20000 个字");
        long s = ((Number) t.get("sender_id")).longValue(), rc = ((Number) t.get("recipient_id")).longValue();
        boolean iAmRecipient = rc == me.id();
        long peer = iAmRecipient ? s : rc;
        Integer active = db.queryForObject("SELECT COUNT(*) FROM sys_user WHERE id=? AND status=1 AND deleted=0", Integer.class, peer);
        if (active == null || active == 0) throw new IllegalArgumentException("对方账号已停用，无法回复");
        checkPair(me.id(), peer);
        List<Map<String, Object>> tpl = pendingOf(me, attachmentIds == null ? List.of() : attachmentIds);
        long mid = insert("INSERT INTO mail_message(thread_id,sender_id,body,created_at) VALUES(?,?,?,NOW())", threadId, me.id(), body);
        attach(mid, me.id(), tpl);
        dropTemplates(tpl);
        if (iAmRecipient) db.update("UPDATE mail_thread SET last_at=NOW(), reply_count=reply_count+1, sender_unread=sender_unread+1, sender_del=0 WHERE id=?", threadId);
        else db.update("UPDATE mail_thread SET last_at=NOW(), recipient_unread=recipient_unread+1, recipient_del=0 WHERE id=?", threadId);
        return Map.of("id", mid);
    }

    @Transactional
    public void star(Me me, long threadId, boolean on) {
        Map<String, Object> t = threadOf(me, threadId);
        boolean iAmRecipient = ((Number) t.get("recipient_id")).longValue() == me.id();
        db.update("UPDATE mail_thread SET " + (iAmRecipient ? "recipient_star" : "sender_star") + "=? WHERE id=?", on ? 1 : 0, threadId);
    }

    /** 删除：只对自己隐藏；双方都删除后才真正清理消息与附件 */
    @Transactional
    public void delete(Me me, List<Long> threadIds) {
        for (Long id : threadIds) {
            Map<String, Object> t;
            try { t = threadOf(me, id); } catch (RuntimeException e) { continue; }
            boolean iAmRecipient = ((Number) t.get("recipient_id")).longValue() == me.id();
            db.update("UPDATE mail_thread SET " + (iAmRecipient ? "recipient_del=1, recipient_unread=0" : "sender_del=1, sender_unread=0") + " WHERE id=?", id);
            purgeIfBothDeleted(id);
        }
    }

    /** 删除已发送里的整批（同一次发送的所有会话） */
    @Transactional
    public void deleteBatch(Me me, String batchId) {
        List<Long> ids = db.queryForList("SELECT id FROM mail_thread WHERE batch_id=? AND sender_id=?", Long.class, batchId, me.id());
        db.update("UPDATE mail_thread SET sender_del=1, sender_unread=0 WHERE batch_id=? AND sender_id=?", batchId, me.id());
        for (Long id : ids) purgeIfBothDeleted(id);
    }

    private void purgeIfBothDeleted(long threadId) {
        Integer both = db.queryForObject("SELECT COUNT(*) FROM mail_thread WHERE id=? AND sender_del=1 AND recipient_del=1", Integer.class, threadId);
        if (both == null || both == 0) return;
        for (Map<String, Object> a : db.queryForList("SELECT x.id,x.chat_file_id FROM mail_attachment x JOIN mail_message m ON m.id=x.message_id WHERE m.thread_id=?", threadId)) {
            db.update("DELETE FROM mail_attachment WHERE id=?", a.get("id"));
            files.releaseFile(((Number) a.get("chat_file_id")).longValue());
        }
        db.update("DELETE FROM mail_message WHERE thread_id=?", threadId);
        db.update("DELETE FROM mail_thread WHERE id=?", threadId);
    }

    /** 已发送里某一批的详情：每个收件人的状态，并能点进各自会话 */
    public Map<String, Object> batch(Me me, String batchId) {
        List<Map<String, Object>> rows = db.queryForList("SELECT t.id threadId,u.real_name realName,d.name deptName,t.recipient_unread=0 readFlag,t.reply_count replies,t.subject,t.kind,t.created_at createdAt "
                + "FROM mail_thread t JOIN sys_user u ON u.id=t.recipient_id LEFT JOIN sys_dept d ON d.id=u.dept_id WHERE t.batch_id=? AND t.sender_id=? ORDER BY t.id LIMIT 1000", batchId, me.id());
        if (rows.isEmpty()) throw new IllegalArgumentException("邮件不存在");
        Map<String, Object> first = rows.get(0);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("subject", first.get("subject"));
        out.put("kind", first.get("kind"));
        out.put("createdAt", first.get("createdAt"));
        out.put("body", db.queryForObject("SELECT body FROM mail_message WHERE thread_id=? ORDER BY id LIMIT 1", String.class, first.get("threadId")));
        out.put("attachments", db.queryForList("SELECT x.id,x.name,x.ext,x.size_bytes size FROM mail_attachment x JOIN mail_message m ON m.id=x.message_id WHERE m.thread_id=? ORDER BY x.id", first.get("threadId")));
        out.put("recipients", rows);
        return out;
    }

    // ------------------------------------------------------------ 附件下载
    public record File(byte[] data, String name, String mime, boolean inline) {}

    public File attachment(Me me, long attachmentId) throws IOException {
        List<Map<String, Object>> r = db.queryForList("SELECT x.name,x.ext,x.chat_file_id,m.thread_id FROM mail_attachment x JOIN mail_message m ON m.id=x.message_id WHERE x.id=?", attachmentId);
        if (r.isEmpty()) throw new IllegalArgumentException("附件不存在");
        threadOf(me, ((Number) r.get(0).get("thread_id")).longValue());
        ChatService.Download d = files.readStored(((Number) r.get(0).get("chat_file_id")).longValue(), String.valueOf(r.get(0).get("name")));
        String ext = String.valueOf(r.get(0).get("ext"));
        boolean img = IMAGES.contains(ext);
        return new File(d.data(), d.name(), img ? (ext.equals("jpg") ? "image/jpeg" : "image/" + ext) : "application/octet-stream", img);
    }
}
