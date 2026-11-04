package com.scm.service;

import com.scm.security.SessionUser;
import java.io.IOException;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 站内信：管理员、经理向下级发信，收件人可以回复发件人。
 * 发送范围：管理员可以发给全系统、指定部门（含下级部门）或指定人员；
 * 经理只能发给自己负责的部门（含下级部门）里的下级，即业务员和下一级部门的负责人，不能发给管理员或同级。
 * 附件复用群组空间的文件存储（按内容去重，保存在 chat-files 目录）。
 */
@Service
public class MailService {
  static final int SUBJECT_MAX = 100, BODY_MAX = 5000, ATTACH_MAX = 5, THREAD_LIMIT = 100;
  private final JdbcTemplate db;
  private final ChatService files;
  private final AuditLogger audit;

  public MailService(JdbcTemplate db, ChatService files, AuditLogger audit) { this.db = db; this.files = files; this.audit = audit; }

  // ------------------------------------------------------------ 发送范围
  private Map<Long, List<Long>> children() {
    Map<Long, List<Long>> kids = new HashMap<>();
    for (Map<String, Object> d : db.queryForList("SELECT id,parent_id FROM department WHERE parent_id IS NOT NULL"))
      kids.computeIfAbsent(((Number) d.get("parent_id")).longValue(), k -> new ArrayList<>()).add(((Number) d.get("id")).longValue());
    return kids;
  }

  private Set<Long> subtree(Collection<Long> roots) {
    Map<Long, List<Long>> kids = children();
    Set<Long> out = new LinkedHashSet<>(roots);
    Deque<Long> q = new ArrayDeque<>(roots);
    while (!q.isEmpty()) for (Long k : kids.getOrDefault(q.poll(), List.of())) if (out.add(k)) q.add(k);
    return out;
  }

  private Set<Long> ledDepartments(SessionUser u) {
    if ("ADMIN".equals(u.role())) return new LinkedHashSet<>(db.queryForList("SELECT id FROM department WHERE status=1", Long.class));
    return subtree(db.queryForList("SELECT id FROM department WHERE manager_id=?", Long.class, u.id()));
  }

  private List<Long> membersOf(Collection<Long> deptIds) {
    if (deptIds.isEmpty()) return List.of();
    String in = String.join(",", Collections.nCopies(deptIds.size(), "?"));
    return db.queryForList("SELECT DISTINCT ud.user_id FROM user_department ud JOIN sys_user u ON u.id=ud.user_id AND u.status=1 WHERE ud.dept_id IN (" + in + ")", Long.class, deptIds.toArray());
  }

  /** 这个人可以发信的全部对象。 */
  Set<Long> pool(SessionUser u) {
    Set<Long> ids = new LinkedHashSet<>();
    if ("ADMIN".equals(u.role())) ids.addAll(db.queryForList("SELECT id FROM sys_user WHERE status=1", Long.class));
    else if ("MANAGER".equals(u.role())) {
      Set<Long> depts = ledDepartments(u);
      if (!depts.isEmpty()) {
        String in = String.join(",", Collections.nCopies(depts.size(), "?"));
        ids.addAll(db.queryForList("SELECT DISTINCT ud.user_id FROM user_department ud JOIN sys_user x ON x.id=ud.user_id AND x.status=1 AND x.role='OPERATOR' WHERE ud.dept_id IN (" + in + ")", Long.class, depts.toArray()));
        ids.addAll(db.queryForList("SELECT DISTINCT d.manager_id FROM department d JOIN sys_user x ON x.id=d.manager_id AND x.status=1 AND x.role='MANAGER' WHERE d.id IN (" + in + ")", Long.class, depts.toArray()));
      }
    }
    ids.remove(u.id());
    return ids;
  }

  public Map<String, Object> options(SessionUser u) {
    Set<Long> pool = pool(u);
    Set<Long> depts = ledDepartments(u);
    List<Map<String, Object>> deptList = new ArrayList<>();
    if (!depts.isEmpty()) {
      String in = String.join(",", Collections.nCopies(depts.size(), "?"));
      deptList = db.queryForList("SELECT id,name FROM department WHERE id IN (" + in + ") ORDER BY id", depts.toArray());
    }
    List<Map<String, Object>> users = new ArrayList<>();
    if (!pool.isEmpty()) {
      String in = String.join(",", Collections.nCopies(pool.size(), "?"));
      users = db.queryForList("SELECT u.id,u.real_name name,u.role,(SELECT GROUP_CONCAT(d.name ORDER BY d.id SEPARATOR '、') FROM user_department ud JOIN department d ON d.id=ud.dept_id WHERE ud.user_id=u.id) dept_name FROM sys_user u WHERE u.id IN (" + in + ") ORDER BY u.real_name,u.id LIMIT 1000", pool.toArray());
    }
    return Map.of("departments", deptList, "users", users, "poolSize", pool.size(), "isAdmin", "ADMIN".equals(u.role()));
  }

  // ------------------------------------------------------------ 发送与回复
  private Set<Long> resolve(SessionUser u, String scope, List<Long> deptIds, List<Long> userIds) {
    Set<Long> pool = pool(u), result = new LinkedHashSet<>();
    switch (scope == null ? "" : scope) {
      case "ALL" -> result.addAll(pool);
      case "DEPT" -> {
        if (deptIds.isEmpty()) throw new IllegalArgumentException("请选择至少一个部门");
        if (!ledDepartments(u).containsAll(deptIds)) throw new AccessDeniedException("所选部门超出你的发送范围");
        for (Long m : membersOf(subtree(deptIds))) if (pool.contains(m)) result.add(m);
      }
      case "USERS" -> {
        if (userIds.isEmpty()) throw new IllegalArgumentException("请选择至少一位收件人");
        if (!pool.containsAll(userIds)) throw new AccessDeniedException("收件人超出你的发送范围，只能发给自己的下级");
        result.addAll(userIds);
      }
      default -> throw new IllegalArgumentException("请选择发送范围");
    }
    if (result.isEmpty()) throw new IllegalArgumentException("所选范围内没有可接收的人员");
    return result;
  }

  private static String text(String v, int max, String label, boolean required) {
    String t = v == null ? "" : v.strip();
    if (required && t.isEmpty()) throw new IllegalArgumentException(label + "不能为空");
    if (t.length() > max) throw new IllegalArgumentException(label + "最多 " + max + " 个字");
    return t;
  }

  @Transactional
  public Map<String, Object> send(SessionUser u, String subject, String body, String scope, List<Long> deptIds, List<Long> userIds, List<MultipartFile> attachments) throws IOException {
    if (!"ADMIN".equals(u.role()) && !"MANAGER".equals(u.role())) throw new AccessDeniedException("只有管理员和经理可以发起站内信");
    String sub = text(subject, SUBJECT_MAX, "主题", true), txt = text(body, BODY_MAX, "正文", true);
    Set<Long> to = resolve(u, scope, deptIds, userIds);
    long id = insertMessage(u, null, null, sub, txt, scope, to, attachments);
    audit.log(u.id(), "MAIL_SEND", "MAIL", id, "发送了站内信「" + sub + "」，收件人 " + to.size() + " 人");
    return Map.of("id", id, "recipients", to.size());
  }

  @Transactional
  public Map<String, Object> reply(SessionUser u, long parentId, String body, List<MultipartFile> attachments) throws IOException {
    List<Map<String, Object>> p = db.queryForList("SELECT m.id,m.thread_id,m.sender_id,m.subject FROM mail_message m JOIN mail_recipient r ON r.message_id=m.id AND r.user_id=? WHERE m.id=?", u.id(), parentId);
    if (p.isEmpty()) throw new AccessDeniedException("只能回复发给你的站内信");
    long sender = ((Number) p.get(0).get("sender_id")).longValue();
    Integer active = db.queryForObject("SELECT COUNT(*) FROM sys_user WHERE id=? AND status=1", Integer.class, sender);
    if (active == null || active == 0) throw new IllegalArgumentException("对方账号已停用，无法回复");
    String sub = String.valueOf(p.get(0).get("subject"));
    if (!sub.startsWith("Re: ")) sub = "Re: " + sub;
    if (sub.length() > 120) sub = sub.substring(0, 120);
    String txt = text(body, BODY_MAX, "回复内容", true);
    long thread = p.get(0).get("thread_id") == null ? parentId : ((Number) p.get(0).get("thread_id")).longValue();
    long id = insertMessage(u, thread, parentId, sub, txt, null, Set.of(sender), attachments);
    audit.log(u.id(), "MAIL_REPLY", "MAIL", id, "回复了站内信「" + sub + "」");
    return Map.of("id", id);
  }

  private long insertMessage(SessionUser u, Long thread, Long parent, String subject, String body, String scope, Set<Long> to, List<MultipartFile> attachments) throws IOException {
    List<MultipartFile> files = attachments == null ? List.of() : attachments.stream().filter(f -> f != null && !f.isEmpty()).toList();
    if (files.size() > ATTACH_MAX) throw new IllegalArgumentException("一封信最多 " + ATTACH_MAX + " 个附件");
    for (MultipartFile f : files) {
      String n = cleanName(f.getOriginalFilename()), ext = n.contains(".") ? n.substring(n.lastIndexOf('.') + 1) : "";
      if (!ChatService.attachmentAllowed(ext, f.getSize())) throw new IllegalArgumentException("附件「" + n + "」不符合要求：仅支持图片（≤10MB）以及 pdf、Word、Excel、PowerPoint、txt、zip（≤30MB）");
    }
    db.update("INSERT INTO mail_message(thread_id,parent_id,sender_id,subject,body,scope_type) VALUES(?,?,?,?,?,?)", thread, parent, u.id(), subject, body, scope);
    long id = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    if (thread == null) db.update("UPDATE mail_message SET thread_id=? WHERE id=?", id, id);
    List<Object[]> rows = new ArrayList<>();
    for (Long r : to) rows.add(new Object[] { id, r });
    db.batchUpdate("INSERT INTO mail_recipient(message_id,user_id) VALUES(?,?)", rows);
    for (MultipartFile f : files) {
      String n = cleanName(f.getOriginalFilename()), ext = n.substring(n.lastIndexOf('.') + 1);
      byte[] bytes = f.getBytes();
      long fid = this.files.storeAttachment(bytes, ext);
      db.update("INSERT INTO mail_attachment(message_id,file_id,file_name,size_bytes) VALUES(?,?,?,?)", id, fid, n, bytes.length);
    }
    return id;
  }

  private static String cleanName(String n) {
    String s = n == null ? "file" : n.replace('\\', '/');
    s = s.substring(s.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}]", "").trim();
    if (s.length() > 120) { String e = s.contains(".") ? s.substring(s.lastIndexOf('.')) : ""; s = s.substring(0, 120 - e.length()) + e; }
    return s.isEmpty() || !s.contains(".") ? "file.txt" : s;
  }

  // ------------------------------------------------------------ 查看
  public Map<String, Object> inbox(SessionUser u, boolean unreadOnly, int page, int size) {
    size = Math.max(1, Math.min(size, 50)); page = Math.max(1, page);
    String where = "r.user_id=?" + (unreadOnly ? " AND r.read_at IS NULL" : "");
    Integer total = db.queryForObject("SELECT COUNT(*) FROM mail_recipient r WHERE " + where, Integer.class, u.id());
    List<Map<String, Object>> items = db.queryForList("SELECT m.id,m.thread_id threadId,m.subject,LEFT(m.body,60) preview,m.created_at createdAt,COALESCE(NULLIF(s.real_name,''),s.username) senderName,r.read_at IS NOT NULL isRead,EXISTS(SELECT 1 FROM mail_attachment a WHERE a.message_id=m.id) hasAttachment FROM mail_recipient r JOIN mail_message m ON m.id=r.message_id JOIN sys_user s ON s.id=m.sender_id WHERE " + where + " ORDER BY m.id DESC LIMIT ? OFFSET ?", u.id(), size, (page - 1) * size);
    return Map.of("items", items, "total", total == null ? 0 : total, "page", page, "size", size);
  }

  public Map<String, Object> sent(SessionUser u, int page, int size) {
    size = Math.max(1, Math.min(size, 50)); page = Math.max(1, page);
    Integer total = db.queryForObject("SELECT COUNT(*) FROM mail_message WHERE sender_id=?", Integer.class, u.id());
    List<Map<String, Object>> items = db.queryForList("SELECT m.id,m.thread_id threadId,m.subject,LEFT(m.body,60) preview,m.created_at createdAt,(SELECT COUNT(*) FROM mail_recipient r WHERE r.message_id=m.id) recipientCount,(SELECT COUNT(*) FROM mail_recipient r WHERE r.message_id=m.id AND r.read_at IS NOT NULL) readCount,(SELECT GROUP_CONCAT(COALESCE(NULLIF(u2.real_name,''),u2.username) SEPARATOR '、') FROM mail_recipient r2 JOIN sys_user u2 ON u2.id=r2.user_id WHERE r2.message_id=m.id) recipientNames,EXISTS(SELECT 1 FROM mail_attachment a WHERE a.message_id=m.id) hasAttachment FROM mail_message m WHERE m.sender_id=? ORDER BY m.id DESC LIMIT ? OFFSET ?", u.id(), size, (page - 1) * size);
    return Map.of("items", items, "total", total == null ? 0 : total, "page", page, "size", size);
  }

  public int unread(SessionUser u) {
    Integer n = db.queryForObject("SELECT COUNT(*) FROM mail_recipient WHERE user_id=? AND read_at IS NULL", Integer.class, u.id());
    return n == null ? 0 : n;
  }

  /** 打开一封信：返回同一会话里自己发出或收到的全部信件，并把其中发给自己的标为已读。 */
  @Transactional
  public Map<String, Object> detail(SessionUser u, long id, boolean canReplyPermission) {
    List<Map<String, Object>> head = db.queryForList("SELECT thread_id FROM mail_message m WHERE m.id=? AND (m.sender_id=? OR EXISTS(SELECT 1 FROM mail_recipient r WHERE r.message_id=m.id AND r.user_id=?))", id, u.id(), u.id());
    if (head.isEmpty()) throw new AccessDeniedException("无权查看这封信");
    long thread = head.get(0).get("thread_id") == null ? id : ((Number) head.get(0).get("thread_id")).longValue();
    List<Map<String, Object>> msgs = db.queryForList("SELECT m.id,m.parent_id parentId,m.sender_id senderId,m.subject,m.body,m.created_at createdAt,COALESCE(NULLIF(s.real_name,''),s.username) senderName,EXISTS(SELECT 1 FROM mail_recipient r WHERE r.message_id=m.id AND r.user_id=?) toMe FROM mail_message m JOIN sys_user s ON s.id=m.sender_id WHERE m.thread_id=? AND (m.sender_id=? OR EXISTS(SELECT 1 FROM mail_recipient r WHERE r.message_id=m.id AND r.user_id=?)) ORDER BY m.id LIMIT " + THREAD_LIMIT, u.id(), thread, u.id(), u.id());
    for (Map<String, Object> m : msgs) {
      long mid = ((Number) m.get("id")).longValue();
      boolean mine = ((Number) m.get("senderId")).longValue() == u.id();
      m.put("mine", mine);
      m.put("canReply", !mine && Boolean.TRUE.equals(toBool(m.get("toMe"))) && canReplyPermission);
      m.put("attachments", db.queryForList("SELECT id,file_name name,size_bytes size FROM mail_attachment WHERE message_id=? ORDER BY id", mid));
      if (mine) m.put("recipients", db.queryForList("SELECT COALESCE(NULLIF(x.real_name,''),x.username) name,r.read_at IS NOT NULL isRead FROM mail_recipient r JOIN sys_user x ON x.id=r.user_id WHERE r.message_id=? ORDER BY x.id LIMIT 50", mid));
      if (mine) m.put("recipientTotal", db.queryForObject("SELECT COUNT(*) FROM mail_recipient WHERE message_id=?", Integer.class, mid));
    }
    db.update("UPDATE mail_recipient SET read_at=NOW() WHERE user_id=? AND read_at IS NULL AND message_id IN (SELECT id FROM mail_message WHERE thread_id=?)", u.id(), thread);
    return Map.of("threadId", thread, "items", msgs);
  }

  private static Boolean toBool(Object v) { return v instanceof Boolean b ? b : v instanceof Number n && n.intValue() != 0; }

  public ChatService.Download attachment(SessionUser u, long attId) throws IOException {
    List<Map<String, Object>> r = db.queryForList("SELECT a.file_id,a.file_name,a.message_id FROM mail_attachment a JOIN mail_message m ON m.id=a.message_id WHERE a.id=? AND (m.sender_id=? OR EXISTS(SELECT 1 FROM mail_recipient x WHERE x.message_id=m.id AND x.user_id=?))", attId, u.id(), u.id());
    if (r.isEmpty()) throw new AccessDeniedException("无权下载该附件");
    return files.readStored(((Number) r.get(0).get("file_id")).longValue(), String.valueOf(r.get(0).get("file_name")));
  }
}
