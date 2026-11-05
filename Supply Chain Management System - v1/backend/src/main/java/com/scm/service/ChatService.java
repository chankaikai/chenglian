package com.scm.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.scm.security.SessionUser;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.*;
import javax.imageio.ImageIO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/**
 * 群组空间。部门群随部门成员变化自动入群、退群（监听 {@link DepartmentService.MembershipEvent}，与成员变更同一事务）。
 * 聊天文件保存在 {scm.data-dir}/chat-files 下，数据库只存路径；下载一律经过后端鉴权，不提供静态目录访问。
 */
@Service
public class ChatService {
  static final int TEXT_MAX = 2000, RECALL_SECONDS = 120, PAGE = 30;
  static final long IMAGE_MAX = 10L * 1024 * 1024, FILE_MAX = 30L * 1024 * 1024;
  static final Set<String> IMAGE_EXT = Set.of("jpg", "jpeg", "png", "webp", "gif");
  static final Set<String> FILE_EXT = Set.of("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "zip");
  private static final String UNAVAILABLE = "该消息已不可用";

  private final JdbcTemplate db;
  private final AuditLogger audit;
  private final ObjectMapper json = new ObjectMapper();
  private final Path root;

  public ChatService(JdbcTemplate db, AuditLogger audit, @Value("${scm.data-dir:./data}") String dataDir) {
    this.db = db; this.audit = audit; this.root = Paths.get(dataDir, "chat-files").toAbsolutePath().normalize();
  }

  // ---------------------------------------------------------------- 部门群与成员联动
  /** 每个部门一个群；群名始终取部门当前名称，所以部门改名不需要改群。 */
  public long ensureDeptGroup(long deptId) {
    db.update("INSERT IGNORE INTO chat_conversation(conv_type,dept_id) VALUES('GROUP',?)", deptId);
    return db.queryForObject("SELECT id FROM chat_conversation WHERE dept_id=?", Long.class, deptId);
  }

  @EventListener
  public void onMembership(DepartmentService.MembershipEvent e) {
    if ("JOIN".equals(e.type())) joinGroup(e.userId(), e.deptId());
    else if ("LEAVE".equals(e.type())) leaveGroup(e.userId(), e.deptId());
    else if ("DELETE".equals(e.type())) purgeDeptGroup(e.deptId());
  }

  /** 入群：重新加入的人看不到离开前的聊天记录（first_visible_id 记在入群那一刻的最后一条消息之后）。 */
  void joinGroup(long userId, long deptId) {
    long conv = ensureDeptGroup(deptId);
    Long max = db.queryForObject("SELECT COALESCE(MAX(id),0) FROM chat_message WHERE conversation_id=?", Long.class, conv);
    Integer active = db.queryForObject("SELECT COUNT(*) FROM chat_member WHERE conversation_id=? AND user_id=? AND left_at IS NULL", Integer.class, conv, userId);
    if (active != null && active > 0) return;
    int updated = db.update("UPDATE chat_member SET left_at=NULL,joined_at=NOW(),first_visible_id=?,last_read_id=? WHERE conversation_id=? AND user_id=?", max, max, conv, userId);
    if (updated == 0) db.update("INSERT INTO chat_member(conversation_id,user_id,first_visible_id,last_read_id) VALUES(?,?,?,?)", conv, userId, max, max);
    system(conv, userName(userId) + " 加入了群聊");
  }

  /**
   * 退群（被移出、调走）：只改这几处，且都在调用方的事务内。
   * 1) chat_member.left_at 置时间，之后不能看消息、不能下载。
   * 2) 此人在该群发的消息 chat_message.status 改为 UNAVAILABLE，正文清空，群内显示“该消息已不可用”。
   * 3) 这些消息引用的 chat_file.ref_count 减一，减到 0 才删除物理文件。
   * 4) 此人自己的收藏（chat_favorite）原样保留；别人收藏了此人的消息也保留快照。
   */
  void leaveGroup(long userId, long deptId) {
    List<Long> convs = db.queryForList("SELECT id FROM chat_conversation WHERE dept_id=?", Long.class, deptId);
    if (convs.isEmpty()) return;
    long conv = convs.get(0);
    if (db.update("UPDATE chat_member SET left_at=NOW() WHERE conversation_id=? AND user_id=? AND left_at IS NULL", conv, userId) == 0) return;
    for (Map<String, Object> m : db.queryForList("SELECT id,file_id FROM chat_message WHERE conversation_id=? AND sender_id=? AND status='NORMAL'", conv, userId)) {
      if (m.get("file_id") != null) release(((Number) m.get("file_id")).longValue());
    }
    db.update("UPDATE chat_message SET status='UNAVAILABLE',content=NULL WHERE conversation_id=? AND sender_id=? AND status IN ('NORMAL','RECALLED')", conv, userId);
    system(conv, userName(userId) + " 退出了群聊");
  }

  void purgeDeptGroup(long deptId) {
    for (Long conv : db.queryForList("SELECT id FROM chat_conversation WHERE dept_id=?", Long.class, deptId)) {
      for (Map<String, Object> m : db.queryForList("SELECT file_id FROM chat_message WHERE conversation_id=? AND status='NORMAL' AND file_id IS NOT NULL", conv)) release(((Number) m.get("file_id")).longValue());
      db.update("DELETE FROM chat_message WHERE conversation_id=?", conv);
      db.update("DELETE FROM chat_member WHERE conversation_id=?", conv);
      db.update("DELETE FROM chat_draft WHERE conversation_id=?", conv);
      db.update("DELETE FROM chat_conversation WHERE id=?", conv);
    }
  }

  /** 启动时补齐：每个部门有群，现有部门成员都已入群（旧数据迁移用）。 */
  @Transactional
  public void backfill() {
    for (Long d : db.queryForList("SELECT id FROM department", Long.class)) ensureDeptGroup(d);
    db.update("INSERT IGNORE INTO chat_member(conversation_id,user_id) SELECT c.id,ud.user_id FROM user_department ud JOIN chat_conversation c ON c.dept_id=ud.dept_id");
  }

  // ---------------------------------------------------------------- 会话
  private Map<String, Object> membership(SessionUser u, long convId) {
    List<Map<String, Object>> r = db.queryForList("SELECT c.id,c.conv_type,c.dept_id,c.direct_key,m.first_visible_id,m.last_read_id FROM chat_conversation c JOIN chat_member m ON m.conversation_id=c.id AND m.user_id=? AND m.left_at IS NULL WHERE c.id=?", u.id(), convId);
    if (r.isEmpty()) throw new AccessDeniedException("你不在该会话中，无法查看");
    Map<String, Object> c = r.get(0);
    if ("GROUP".equals(c.get("conv_type"))) {
      Integer n = db.queryForObject("SELECT COUNT(*) FROM department WHERE id=?", Integer.class, c.get("dept_id"));
      if (n == null || n == 0) throw new AccessDeniedException("该群已不存在");
    }
    return c;
  }

  private boolean readOnly(SessionUser u, Map<String, Object> c) {
    if ("GROUP".equals(c.get("conv_type"))) {
      Integer st = db.queryForObject("SELECT status FROM department WHERE id=?", Integer.class, c.get("dept_id"));
      return st == null || st != 1;
    }
    return !canContact(u.id(), otherOf(String.valueOf(c.get("direct_key")), u.id()));
  }

  private static long otherOf(String key, long me) {
    String[] p = key.split("_");
    long a = Long.parseLong(p[0]), b = Long.parseLong(p[1]);
    return a == me ? b : a;
  }

  public List<Map<String, Object>> conversations(SessionUser u) {
    List<Map<String, Object>> rows = db.queryForList(
        "SELECT c.id,c.conv_type,c.dept_id,c.direct_key,c.last_message_id,c.last_message_at,m.first_visible_id,m.last_read_id,d.name dept_name,d.status dept_status FROM chat_member m JOIN chat_conversation c ON c.id=m.conversation_id LEFT JOIN department d ON d.id=c.dept_id WHERE m.user_id=? AND m.left_at IS NULL AND (c.conv_type='DIRECT' OR d.id IS NOT NULL) ORDER BY COALESCE(c.last_message_at,m.joined_at) DESC LIMIT 100", u.id());
    Map<Long, Integer> unread = unreadMap(u.id());
    boolean anyDirect = false;
    for (Map<String, Object> r : rows) if ("DIRECT".equals(r.get("conv_type"))) { anyDirect = true; break; }
    Set<Long> mine = anyDirect ? visibleUserIds(u) : Set.of();
    List<Map<String, Object>> out = new ArrayList<>();
    for (Map<String, Object> r : rows) {
      long id = ((Number) r.get("id")).longValue();
      boolean group = "GROUP".equals(r.get("conv_type"));
      Map<String, Object> o = new LinkedHashMap<>();
      o.put("id", id); o.put("type", r.get("conv_type")); o.put("unread", unread.getOrDefault(id, 0));
      if (group) {
        o.put("name", r.get("dept_name"));
        o.put("readOnly", ((Number) r.get("dept_status")).intValue() != 1);
        o.put("memberCount", db.queryForObject("SELECT COUNT(*) FROM chat_member WHERE conversation_id=? AND left_at IS NULL", Integer.class, id));
      } else {
        long other = otherOf(String.valueOf(r.get("direct_key")), u.id());
        o.put("name", userName(other)); o.put("otherId", other);
        o.put("readOnly", !(mine.contains(other) || canContact(u.id(), other)));
      }
      o.put("lastAt", r.get("last_message_at"));
      o.put("lastText", r.get("last_message_id") == null ? "" : preview(((Number) r.get("last_message_id")).longValue(), ((Number) r.get("first_visible_id")).longValue()));
      out.add(o);
    }
    return out;
  }

  private String preview(long msgId, long firstVisible) {
    if (msgId <= firstVisible) return "";
    List<Map<String, Object>> r = db.queryForList("SELECT m.msg_type,m.content,m.status,u.real_name FROM chat_message m LEFT JOIN sys_user u ON u.id=m.sender_id WHERE m.id=?", msgId);
    if (r.isEmpty()) return "";
    Map<String, Object> m = r.get(0);
    String st = String.valueOf(m.get("status"));
    if ("UNAVAILABLE".equals(st)) return UNAVAILABLE;
    if ("RECALLED".equals(st)) return "撤回了一条消息";
    String t = String.valueOf(m.get("msg_type")), c = m.get("content") == null ? "" : String.valueOf(m.get("content"));
    String who = m.get("real_name") == null ? "" : m.get("real_name") + "：";
    return switch (t) {
      case "IMAGE" -> who + "[图片]";
      case "FILE" -> who + "[文件] " + jsonField(c, "name");
      case "LOCATION" -> who + "[位置] " + jsonField(c, "name");
      case "SYSTEM" -> c;
      default -> who + (c.length() > 40 ? c.substring(0, 40) + "…" : c);
    };
  }

  private Map<Long, Integer> unreadMap(long userId) {
    Map<Long, Integer> r = new HashMap<>();
    db.query("SELECT cm.conversation_id cid,COUNT(*) n FROM chat_member cm JOIN chat_message m ON m.conversation_id=cm.conversation_id AND m.id>GREATEST(cm.last_read_id,cm.first_visible_id) AND (m.sender_id IS NULL OR m.sender_id<>cm.user_id) AND m.msg_type<>'SYSTEM' AND m.status='NORMAL' WHERE cm.user_id=? AND cm.left_at IS NULL GROUP BY cm.conversation_id", rs -> { r.put(rs.getLong("cid"), rs.getInt("n")); }, userId);
    return r;
  }

  public int unreadTotal(SessionUser u) { int s = 0; for (int v : unreadMap(u.id()).values()) s += v; return s; }

  public Map<String, Object> members(SessionUser u, long convId) {
    Map<String, Object> c = membership(u, convId);
    List<Map<String, Object>> list = db.queryForList("SELECT u.id,u.real_name name,u.job_title,u.role FROM chat_member m JOIN sys_user u ON u.id=m.user_id WHERE m.conversation_id=? AND m.left_at IS NULL ORDER BY u.id", convId);
    Long leader = "GROUP".equals(c.get("conv_type")) ? db.queryForObject("SELECT manager_id FROM department WHERE id=?", Long.class, c.get("dept_id")) : null;
    for (Map<String, Object> m : list) m.put("leader", leader != null && leader.equals(((Number) m.get("id")).longValue()));
    return Map.of("items", list, "readOnly", readOnly(u, c));
  }

  // ---------------------------------------------------------------- 通讯录
  Set<Long> visibleUserIds(SessionUser u) {
    return visibleUserIds(u.id(), u.role());
  }

  /** 管理员看全部；经理看自己所在或负责的部门（含下级）成员和管理员；业务员只看同部门同事和这些部门的负责人。 */
  Set<Long> visibleUserIds(long userId, String role) {
    Set<Long> ids = new HashSet<>();
    if ("ADMIN".equals(role)) { ids.addAll(db.queryForList("SELECT id FROM sys_user WHERE status=1", Long.class)); ids.remove(userId); return ids; }
    Set<Long> depts = new HashSet<>(db.queryForList("SELECT dept_id FROM user_department WHERE user_id=?", Long.class, userId));
    if ("MANAGER".equals(role)) {
      depts.addAll(db.queryForList("SELECT id FROM department WHERE manager_id=?", Long.class, userId));
      Map<Long, List<Long>> kids = new HashMap<>();
      for (Map<String, Object> d : db.queryForList("SELECT id,parent_id FROM department WHERE parent_id IS NOT NULL"))
        kids.computeIfAbsent(((Number) d.get("parent_id")).longValue(), k -> new ArrayList<>()).add(((Number) d.get("id")).longValue());
      Deque<Long> q = new ArrayDeque<>(depts);
      while (!q.isEmpty()) for (Long k : kids.getOrDefault(q.poll(), List.of())) if (depts.add(k)) q.add(k);
      ids.addAll(db.queryForList("SELECT id FROM sys_user WHERE status=1 AND role='ADMIN'", Long.class));
    }
    if (!depts.isEmpty()) {
      String in = String.join(",", Collections.nCopies(depts.size(), "?"));
      ids.addAll(db.queryForList("SELECT DISTINCT ud.user_id FROM user_department ud JOIN sys_user u ON u.id=ud.user_id AND u.status=1 WHERE ud.dept_id IN (" + in + ")", Long.class, depts.toArray()));
      if (!"MANAGER".equals(role)) ids.addAll(db.queryForList("SELECT DISTINCT d.manager_id FROM department d JOIN sys_user u ON u.id=d.manager_id AND u.status=1 WHERE d.id IN (" + in + ")", Long.class, depts.toArray()));
    }
    ids.remove(userId);
    return ids;
  }

  private final java.util.concurrent.ConcurrentHashMap<String, Object[]> contactCache = new java.util.concurrent.ConcurrentHashMap<>();

  /** 私聊是否还有共同可见范围；每 3 秒轮询都会问，所以缓存 30 秒。 */
  boolean canContact(long a, long b) {
    String key = Math.min(a, b) + "_" + Math.max(a, b);
    Object[] e = contactCache.get(key); long now = System.currentTimeMillis();
    if (e != null && now - (Long) e[0] < 30000) return (Boolean) e[1];
    boolean v = computeCanContact(a, b);
    if (contactCache.size() > 5000) contactCache.clear();
    contactCache.put(key, new Object[] { now, v });
    return v;
  }

  private boolean computeCanContact(long a, long b) {
    String ra = role(a), rb = role(b);
    if (ra == null || rb == null) return false;
    return visibleUserIds(a, ra).contains(b) || visibleUserIds(b, rb).contains(a);
  }

  private String role(long id) { List<String> r = db.queryForList("SELECT role FROM sys_user WHERE id=? AND status=1", String.class, id); return r.isEmpty() ? null : r.get(0); }

  public Map<String, Object> contacts(SessionUser u, String keyword, int page, int size) {
    Set<Long> ids = visibleUserIds(u);
    if (ids.isEmpty()) return Map.of("items", List.of(), "total", 0, "page", page, "size", size);
    String in = String.join(",", Collections.nCopies(ids.size(), "?"));
    List<Object> args = new ArrayList<>(ids);
    String where = "u.id IN (" + in + ")";
    if (keyword != null && !keyword.isBlank()) { where += " AND (u.real_name LIKE ? OR u.username LIKE ?)"; String k = "%" + keyword.trim() + "%"; args.add(k); args.add(k); }
    Integer total = db.queryForObject("SELECT COUNT(*) FROM sys_user u WHERE " + where, Integer.class, args.toArray());
    size = Math.max(1, Math.min(size, 100)); page = Math.max(1, page);
    List<Object> a2 = new ArrayList<>(args); a2.add(size); a2.add((page - 1) * size);
    List<Map<String, Object>> items = db.queryForList("SELECT u.id,u.real_name name,u.job_title,u.role,(SELECT GROUP_CONCAT(d.name ORDER BY d.id SEPARATOR '、') FROM user_department ud JOIN department d ON d.id=ud.dept_id WHERE ud.user_id=u.id) dept_name FROM sys_user u WHERE " + where + " ORDER BY u.real_name,u.id LIMIT ? OFFSET ?", a2.toArray());
    return Map.of("items", items, "total", total == null ? 0 : total, "page", page, "size", size);
  }

  private void mustSee(SessionUser u, long otherId) {
    if (!visibleUserIds(u).contains(otherId)) throw new AccessDeniedException("你无权查看该联系人");
  }

  /** 联系人资料：手机号默认打码，点击“查看完整手机号”才返回并写日志。 */
  public Map<String, Object> contactProfile(SessionUser u, long otherId) {
    mustSee(u, otherId);
    Map<String, Object> r = db.queryForMap("SELECT id,real_name name,job_title,role,phone,public_id,avatar_url FROM sys_user WHERE id=?", otherId);
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("id", r.get("id")); o.put("name", r.get("name")); o.put("jobTitle", r.get("job_title")); o.put("role", r.get("role")); o.put("publicId", r.get("public_id"));
    o.put("phoneMasked", r.get("phone") == null ? "" : AuditLogger.maskPhone(String.valueOf(r.get("phone"))));
    o.put("hasPhone", r.get("phone") != null && !String.valueOf(r.get("phone")).isBlank());
    o.put("avatarUrl", r.get("avatar_url"));
    o.put("departments", db.queryForList("SELECT d.id,d.name FROM user_department ud JOIN department d ON d.id=ud.dept_id WHERE ud.user_id=? ORDER BY d.id", otherId));
    return o;
  }

  public Map<String, Object> revealPhone(SessionUser u, long otherId) {
    mustSee(u, otherId);
    String phone = db.queryForObject("SELECT phone FROM sys_user WHERE id=?", String.class, otherId);
    audit.log(u.id(), "VIEW_PHONE", "CHAT", otherId, "查看了" + userName(otherId) + "的完整手机号");
    return Map.of("phone", phone == null ? "" : phone);
  }

  @Transactional
  public Map<String, Object> openDirect(SessionUser u, long otherId) {
    if (otherId == u.id()) throw new IllegalArgumentException("不能和自己聊天");
    mustSee(u, otherId);
    String key = Math.min(u.id(), otherId) + "_" + Math.max(u.id(), otherId);
    db.update("INSERT IGNORE INTO chat_conversation(conv_type,direct_key) VALUES('DIRECT',?)", key);
    long id = db.queryForObject("SELECT id FROM chat_conversation WHERE direct_key=?", Long.class, key);
    db.update("INSERT IGNORE INTO chat_member(conversation_id,user_id) VALUES(?,?)", id, u.id());
    db.update("UPDATE chat_member SET left_at=NULL WHERE conversation_id=? AND user_id=?", id, u.id());
    return Map.of("id", id);
  }

  // ---------------------------------------------------------------- 消息
  public Map<String, Object> messages(SessionUser u, long convId, Long afterId, Long beforeId, Long from, int limit) {
    Map<String, Object> c = membership(u, convId);
    long fv = ((Number) c.get("first_visible_id")).longValue();
    String sel = "SELECT m.id,m.sender_id,m.msg_type,m.content,m.file_id,m.status,m.created_at,TIMESTAMPDIFF(SECOND,m.created_at,NOW()) age,us.real_name sender_name,f.id fav_id FROM chat_message m LEFT JOIN sys_user us ON us.id=m.sender_id LEFT JOIN chat_favorite f ON f.user_id=? AND f.message_id=m.id WHERE m.conversation_id=? AND m.id>?";
    List<Map<String, Object>> rows;
    boolean hasMore = false;
    if (afterId != null) {
      rows = db.queryForList(sel + " AND m.id>? ORDER BY m.id ASC LIMIT 100", u.id(), convId, fv, afterId);
    } else {
      int lim = Math.max(1, Math.min(limit <= 0 ? PAGE : limit, 50));
      rows = beforeId != null
          ? db.queryForList(sel + " AND m.id<? ORDER BY m.id DESC LIMIT ?", u.id(), convId, fv, beforeId, lim + 1)
          : db.queryForList(sel + " ORDER BY m.id DESC LIMIT ?", u.id(), convId, fv, lim + 1);
      if (rows.size() > lim) { hasMore = true; rows = new ArrayList<>(rows.subList(0, lim)); }
      Collections.reverse(rows);
    }
    List<Map<String, Object>> items = new ArrayList<>();
    for (Map<String, Object> r : rows) items.add(dto(u, r));
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("items", items); out.put("hasMore", hasMore); out.put("readOnly", readOnly(u, c));
    if (afterId != null && from != null) {
      // 已加载消息可能被撤回或变为不可用，轮询时一并带回状态变化
      List<Map<String, Object>> ch = new ArrayList<>();
      for (Map<String, Object> r : db.queryForList("SELECT m.id,m.sender_id,m.msg_type,m.content,m.file_id,m.status,m.created_at,TIMESTAMPDIFF(SECOND,m.created_at,NOW()) age,us.real_name sender_name,NULL fav_id FROM chat_message m LEFT JOIN sys_user us ON us.id=m.sender_id WHERE m.conversation_id=? AND m.id>=? AND m.id<=? AND m.status<>'NORMAL' ORDER BY m.id LIMIT 200", convId, Math.max(from, fv + 1), afterId)) ch.add(dto(u, r));
      out.put("changed", ch);
    }
    return out;
  }

  private Map<String, Object> dto(SessionUser u, Map<String, Object> r) {
    long id = ((Number) r.get("id")).longValue();
    Long sender = r.get("sender_id") == null ? null : ((Number) r.get("sender_id")).longValue();
    boolean mine = sender != null && sender == u.id();
    String status = String.valueOf(r.get("status")), type = String.valueOf(r.get("msg_type"));
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("id", id); o.put("senderId", sender); o.put("senderName", r.get("sender_name") == null ? "" : r.get("sender_name")); o.put("mine", mine);
    o.put("status", status); o.put("createdAt", r.get("created_at")); o.put("favoriteId", r.get("fav_id"));
    if ("UNAVAILABLE".equals(status)) { o.put("type", "TEXT"); o.put("content", UNAVAILABLE); return o; }
    if ("RECALLED".equals(status)) { o.put("type", "TEXT"); o.put("content", (mine ? "你" : String.valueOf(o.get("senderName"))) + "撤回了一条消息"); return o; }
    o.put("type", type);
    String content = r.get("content") == null ? "" : String.valueOf(r.get("content"));
    if ("IMAGE".equals(type) || "FILE".equals(type)) { o.put("fileName", jsonField(content, "name")); o.put("fileSize", jsonField(content, "size")); }
    else if ("LOCATION".equals(type)) { o.put("locationName", jsonField(content, "name")); o.put("address", jsonField(content, "address")); }
    else o.put("content", content);
    o.put("canRecall", mine && ((Number) r.get("age")).intValue() <= RECALL_SECONDS && !"SYSTEM".equals(type));
    return o;
  }

  private String jsonField(String content, String key) {
    try { com.fasterxml.jackson.databind.JsonNode v = json.readTree(content).get(key); return v == null ? "" : v.asText(); } catch (Exception e) { return ""; }
  }

  private Map<String, Object> writable(SessionUser u, long convId) {
    Map<String, Object> c = membership(u, convId);
    if (readOnly(u, c)) throw new IllegalArgumentException("该会话当前是只读状态，不能发送消息");
    if ("DIRECT".equals(c.get("conv_type"))) {
      long other = otherOf(String.valueOf(c.get("direct_key")), u.id());
      db.update("INSERT IGNORE INTO chat_member(conversation_id,user_id,first_visible_id,last_read_id) VALUES(?,?,0,0)", convId, other);
    }
    return c;
  }

  private Map<String, Object> existing(SessionUser u, String clientId) {
    List<Map<String, Object>> r = db.queryForList("SELECT m.id,m.sender_id,m.msg_type,m.content,m.file_id,m.status,m.created_at,TIMESTAMPDIFF(SECOND,m.created_at,NOW()) age,us.real_name sender_name,NULL fav_id FROM chat_message m LEFT JOIN sys_user us ON us.id=m.sender_id WHERE m.sender_id=? AND m.client_msg_id=?", u.id(), clientId);
    return r.isEmpty() ? null : dto(u, r.get(0));
  }

  private static String clientId(String v) {
    if (v == null || v.isBlank() || v.length() > 50) throw new IllegalArgumentException("缺少消息标识");
    return v.trim();
  }

  @Transactional
  public Map<String, Object> sendText(SessionUser u, long convId, String clientMsgId, String text) {
    String cid = clientId(clientMsgId);
    Map<String, Object> dup = existing(u, cid);
    if (dup != null) return dup;
    writable(u, convId);
    String t = text == null ? "" : text.strip();
    if (t.isEmpty()) throw new IllegalArgumentException("消息不能为空");
    if (t.length() > TEXT_MAX) throw new IllegalArgumentException("单条文字消息最多 " + TEXT_MAX + " 个字");
    return insert(u, convId, "TEXT", t, null, cid);
  }

  private Map<String, Object> insert(SessionUser u, long convId, String type, String content, Long fileId, String cid) {
    try {
      db.update("INSERT INTO chat_message(conversation_id,sender_id,msg_type,content,file_id,client_msg_id) VALUES(?,?,?,?,?,?)", convId, u.id(), type, content, fileId, cid);
    } catch (DuplicateKeyException e) {
      Map<String, Object> dup = existing(u, cid);
      if (dup != null) return dup;
      throw e;
    }
    long id = db.queryForObject("SELECT id FROM chat_message WHERE sender_id=? AND client_msg_id=?", Long.class, u.id(), cid);
    db.update("UPDATE chat_conversation SET last_message_id=?,last_message_at=NOW() WHERE id=?", id, convId);
    db.update("UPDATE chat_member SET last_read_id=GREATEST(last_read_id,?) WHERE conversation_id=? AND user_id=?", id, convId, u.id());
    return existing(u, cid);
  }

  private void system(long convId, String text) {
    db.update("INSERT INTO chat_message(conversation_id,sender_id,msg_type,content) VALUES(?,NULL,'SYSTEM',?)", convId, text);
    Long id = db.queryForObject("SELECT MAX(id) FROM chat_message WHERE conversation_id=?", Long.class, convId);
    db.update("UPDATE chat_conversation SET last_message_id=?,last_message_at=NOW() WHERE id=?", id, convId);
  }

  @Transactional
  public Map<String, Object> sendFile(SessionUser u, long convId, String clientMsgId, MultipartFile file) throws IOException {
    String cid = clientId(clientMsgId);
    Map<String, Object> dup = existing(u, cid);
    if (dup != null) return dup;
    writable(u, convId);
    if (file == null || file.isEmpty()) throw new IllegalArgumentException("请选择要发送的文件");
    String name = cleanName(file.getOriginalFilename());
    String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
    boolean image = IMAGE_EXT.contains(ext);
    if (!image && !FILE_EXT.contains(ext)) throw new IllegalArgumentException("不支持该文件类型，仅支持图片（jpg、png、webp、gif）以及 pdf、Word、Excel、PowerPoint、txt、zip");
    if (image && file.getSize() > IMAGE_MAX) throw new IllegalArgumentException("图片不能超过 10MB");
    if (!image && file.getSize() > FILE_MAX) throw new IllegalArgumentException("文件不能超过 30MB");
    byte[] bytes = file.getBytes();
    long fileId = image ? storeImage(bytes, ext) : storeFile(bytes, ext);
    String content;
    try { content = json.writeValueAsString(Map.of("name", name, "size", bytes.length)); } catch (Exception e) { throw new IllegalStateException(e); }
    return insert(u, convId, image ? "IMAGE" : "FILE", content, fileId, cid);
  }

  private static String cleanName(String n) {
    String s = n == null ? "file" : n.replace('\\', '/');
    s = s.substring(s.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}]", "").trim();
    if (s.length() > 100) { String e = s.contains(".") ? s.substring(s.lastIndexOf('.')) : ""; s = s.substring(0, 100 - e.length()) + e; }
    return s.isEmpty() ? "file" : s;
  }

  // ---------------------------------------------------------------- 文件存储
  private static String sha(byte[] b) {
    try { StringBuilder sb = new StringBuilder(); for (byte x : MessageDigest.getInstance("SHA-256").digest(b)) sb.append(String.format("%02x", x)); return sb.toString(); } catch (Exception e) { throw new IllegalStateException(e); }
  }

  private Path rel(String dir, String ext) {
    LocalDate d = LocalDate.now();
    return Paths.get(dir, String.valueOf(d.getYear()), String.format("%02d", d.getMonthValue()), UUID.randomUUID() + "." + ext);
  }

  private void write(String relPath, byte[] data) throws IOException {
    Path p = root.resolve(relPath).normalize();
    if (!p.startsWith(root)) throw new IllegalArgumentException("非法路径");
    Files.createDirectories(p.getParent());
    Files.write(p, data);
  }

  /** 相同内容（SHA-256）只保存一份，ref_count 记录有多少条消息/收藏在引用它。 */
  private long register(String sha, String path, String thumb, String ext, String mime, long size) {
    List<Long> found = db.queryForList("SELECT id FROM chat_file WHERE sha256=?", Long.class, sha);
    if (!found.isEmpty()) { db.update("UPDATE chat_file SET ref_count=ref_count+1 WHERE id=?", found.get(0)); return found.get(0); }
    db.update("INSERT INTO chat_file(sha256,file_path,thumb_path,ext,mime,size_bytes,ref_count) VALUES(?,?,?,?,?,?,1)", sha, path, thumb, ext, mime, size);
    return db.queryForObject("SELECT id FROM chat_file WHERE sha256=?", Long.class, sha);
  }

  private long storeFile(byte[] bytes, String ext) throws IOException {
    String sha = sha(bytes);
    List<Long> found = db.queryForList("SELECT id FROM chat_file WHERE sha256=?", Long.class, sha);
    if (!found.isEmpty()) return register(sha, null, null, ext, "", 0);
    Path rel = rel("files", ext);
    write(rel.toString(), bytes);
    return register(sha, rel.toString(), null, ext, "application/octet-stream", bytes.length);
  }

  /** 图片：长边超过 1920 压缩到 1920；另存一份长边 480 的缩略图。webp、gif 不做处理（JDK 无内置编码器 / 避免丢动画）。 */
  long storeImage(byte[] bytes, String ext) throws IOException {
    String e = ext.equals("jpeg") ? "jpg" : ext;
    byte[] main = bytes, thumb = null;
    if (e.equals("jpg") || e.equals("png")) {
      BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
      if (img == null) throw new IllegalArgumentException("图片内容无法识别，请确认文件没有损坏");
      if (Math.max(img.getWidth(), img.getHeight()) > 1920) main = encode(scale(img, 1920, e), e);
      thumb = encode(scale(img, 480, e), e);
    } else if (e.equals("gif")) {
      if (ImageIO.read(new ByteArrayInputStream(bytes)) == null) throw new IllegalArgumentException("图片内容无法识别，请确认文件没有损坏");
    } else if (bytes.length < 12 || !(bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F')) {
      throw new IllegalArgumentException("图片内容无法识别，请确认文件没有损坏");
    }
    String sha = sha(main);
    List<Long> found = db.queryForList("SELECT id FROM chat_file WHERE sha256=?", Long.class, sha);
    if (!found.isEmpty()) return register(sha, null, null, e, "", 0);
    Path rel = rel("images", e);
    write(rel.toString(), main);
    String thumbRel = null;
    if (thumb != null) { thumbRel = rel("thumb", e).toString(); write(thumbRel, thumb); }
    String mime = e.equals("jpg") ? "image/jpeg" : "image/" + e;
    return register(sha, rel.toString(), thumbRel, e, mime, main.length);
  }

  private static BufferedImage scale(BufferedImage src, int max, String ext) {
    int w = src.getWidth(), h = src.getHeight();
    double k = Math.min(1.0, (double) max / Math.max(w, h));
    int nw = Math.max(1, (int) Math.round(w * k)), nh = Math.max(1, (int) Math.round(h * k));
    boolean jpg = ext.equals("jpg");
    BufferedImage out = new BufferedImage(nw, nh, jpg ? BufferedImage.TYPE_INT_RGB : BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = out.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    if (jpg) { g.setColor(java.awt.Color.WHITE); g.fillRect(0, 0, nw, nh); }
    g.drawImage(src, 0, 0, nw, nh, null);
    g.dispose();
    return out;
  }

  private static byte[] encode(BufferedImage img, String ext) throws IOException {
    ByteArrayOutputStream o = new ByteArrayOutputStream();
    ImageIO.write(img, ext.equals("jpg") ? "jpg" : "png", o);
    return o.toByteArray();
  }

  /** 引用减一；减到 0 才删除数据库记录和物理文件（事务提交后再删，回滚不会误删）。 */
  private void release(long fileId) {
    db.update("UPDATE chat_file SET ref_count=GREATEST(ref_count-1,0) WHERE id=?", fileId);
    List<Map<String, Object>> r = db.queryForList("SELECT file_path,thumb_path FROM chat_file WHERE id=? AND ref_count=0", fileId);
    if (r.isEmpty()) return;
    String p = (String) r.get(0).get("file_path"), t = (String) r.get(0).get("thumb_path");
    db.update("DELETE FROM chat_file WHERE id=? AND ref_count=0", fileId);
    Runnable del = () -> { for (String x : new String[] { p, t }) if (x != null) { try { Files.deleteIfExists(root.resolve(x).normalize()); } catch (IOException ignored) { } } };
    if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() { @Override public void afterCommit() { del.run(); } });
    else del.run();
  }

  /** 供站内信复用：附件同样按内容去重保存在 chat-files 目录，并占用一个文件引用（站内信不会被删除，所以引用不释放）。 */
  public long storeAttachment(byte[] bytes, String ext) throws IOException {
    String e = ext.toLowerCase(Locale.ROOT);
    return IMAGE_EXT.contains(e) ? storeImage(bytes, e) : storeFile(bytes, e);
  }

  public static boolean attachmentAllowed(String ext, long size) {
    String e = ext.toLowerCase(Locale.ROOT);
    if (IMAGE_EXT.contains(e)) return size <= IMAGE_MAX;
    return FILE_EXT.contains(e) && size <= FILE_MAX;
  }

  public Download readStored(long fileId, String name) throws IOException {
    Map<String, Object> f = db.queryForMap("SELECT file_path,mime FROM chat_file WHERE id=?", fileId);
    Path p = root.resolve((String) f.get("file_path")).normalize();
    if (!p.startsWith(root) || !Files.isRegularFile(p)) throw new IllegalArgumentException("文件已不存在");
    return new Download(Files.readAllBytes(p), name, String.valueOf(f.get("mime")));
  }

  /** 下载结果。 */
  public record Download(byte[] data, String name, String mime) {}

  /**
   * 下载鉴权：用户必须是该消息所在会话的当前成员、消息在其可见范围内且状态正常；
   * 或者这条消息在“我的收藏”里（收藏有自己的引用）。其余一律 403。管理员的原文件下载同样写日志。
   */
  @Transactional
  public Download download(SessionUser u, long messageId, boolean thumb, boolean viaFavoritePermission) throws IOException {
    List<Map<String, Object>> r = db.queryForList("SELECT m.id,m.conversation_id,m.content,m.status,m.file_id,m.msg_type FROM chat_message m WHERE m.id=? AND m.file_id IS NOT NULL", messageId);
    boolean allowed = false; Long fileId = null; String content = null;
    if (!r.isEmpty()) {
      Map<String, Object> m = r.get(0);
      List<Map<String, Object>> mem = db.queryForList("SELECT first_visible_id FROM chat_member WHERE conversation_id=? AND user_id=? AND left_at IS NULL", m.get("conversation_id"), u.id());
      if (!mem.isEmpty() && "NORMAL".equals(m.get("status")) && ((Number) m.get("id")).longValue() > ((Number) mem.get(0).get("first_visible_id")).longValue()) {
        allowed = true; fileId = ((Number) m.get("file_id")).longValue(); content = (String) m.get("content");
      }
    }
    if (!allowed && viaFavoritePermission) {
      List<Map<String, Object>> f = db.queryForList("SELECT file_id,snapshot FROM chat_favorite WHERE user_id=? AND message_id=? AND file_id IS NOT NULL", u.id(), messageId);
      if (!f.isEmpty()) { allowed = true; fileId = ((Number) f.get(0).get("file_id")).longValue(); content = (String) f.get(0).get("snapshot"); }
    }
    if (!allowed) throw new AccessDeniedException("无权下载该文件");
    Map<String, Object> f = db.queryForMap("SELECT file_path,thumb_path,mime FROM chat_file WHERE id=?", fileId);
    String path = thumb && f.get("thumb_path") != null ? (String) f.get("thumb_path") : (String) f.get("file_path");
    Path p = root.resolve(path).normalize();
    if (!p.startsWith(root) || !Files.isRegularFile(p)) throw new IllegalArgumentException("文件已不存在");
    String name = jsonField(content == null ? "" : content, "name");
    if (!thumb && "ADMIN".equals(u.role())) audit.log(u.id(), "DOWNLOAD", "CHAT", messageId, "管理员下载了群组空间文件「" + name + "」");
    return new Download(Files.readAllBytes(p), name.isEmpty() ? "file" : name, String.valueOf(f.get("mime")));
  }

  // ---------------------------------------------------------------- 撤回、已读、草稿
  @Transactional
  public Map<String, Object> recall(SessionUser u, long messageId) {
    List<Map<String, Object>> r = db.queryForList("SELECT sender_id,status,file_id,msg_type,TIMESTAMPDIFF(SECOND,created_at,NOW()) age,conversation_id FROM chat_message WHERE id=?", messageId);
    if (r.isEmpty()) throw new IllegalArgumentException("消息不存在");
    Map<String, Object> m = r.get(0);
    membership(u, ((Number) m.get("conversation_id")).longValue());
    if (m.get("sender_id") == null || ((Number) m.get("sender_id")).longValue() != u.id()) throw new AccessDeniedException("只能撤回自己发送的消息");
    if (!"NORMAL".equals(m.get("status")) || "SYSTEM".equals(m.get("msg_type"))) throw new IllegalArgumentException("该消息不能撤回");
    if (((Number) m.get("age")).intValue() > RECALL_SECONDS) throw new IllegalArgumentException("发送超过 2 分钟的消息不能撤回");
    db.update("UPDATE chat_message SET status='RECALLED',content=NULL WHERE id=?", messageId);
    if (m.get("file_id") != null) release(((Number) m.get("file_id")).longValue());
    return Map.of("ok", true);
  }

  public Map<String, Object> markRead(SessionUser u, long convId, long lastId) {
    membership(u, convId);
    db.update("UPDATE chat_member SET last_read_id=GREATEST(last_read_id,LEAST(?,(SELECT COALESCE(MAX(id),0) FROM chat_message WHERE conversation_id=?))) WHERE conversation_id=? AND user_id=?", lastId, convId, convId, u.id());
    return Map.of("ok", true);
  }

  public Map<String, Object> getDraft(SessionUser u, long convId) {
    membership(u, convId);
    List<String> r = db.queryForList("SELECT content FROM chat_draft WHERE user_id=? AND conversation_id=?", String.class, u.id(), convId);
    return Map.of("content", r.isEmpty() || r.get(0) == null ? "" : r.get(0));
  }

  public Map<String, Object> saveDraft(SessionUser u, long convId, String content) {
    membership(u, convId);
    String c = content == null ? "" : content;
    if (c.length() > TEXT_MAX) c = c.substring(0, TEXT_MAX);
    if (c.isBlank()) db.update("DELETE FROM chat_draft WHERE user_id=? AND conversation_id=?", u.id(), convId);
    else db.update("INSERT INTO chat_draft(user_id,conversation_id,content) VALUES(?,?,?) ON DUPLICATE KEY UPDATE content=VALUES(content)", u.id(), convId, c);
    return Map.of("ok", true);
  }

  // ---------------------------------------------------------------- 收藏
  /** 收藏保存一份快照；文件收藏额外占一个文件引用，所以原消息被撤回、退群后收藏仍可查看和下载。 */
  @Transactional
  public Map<String, Object> favorite(SessionUser u, long messageId) {
    List<Map<String, Object>> r = db.queryForList("SELECT m.id,m.conversation_id,m.msg_type,m.content,m.status,m.file_id,us.real_name sender_name FROM chat_message m LEFT JOIN sys_user us ON us.id=m.sender_id WHERE m.id=?", messageId);
    if (r.isEmpty()) throw new IllegalArgumentException("消息不存在");
    Map<String, Object> m = r.get(0);
    Map<String, Object> mem = membership(u, ((Number) m.get("conversation_id")).longValue());
    if (((Number) m.get("id")).longValue() <= ((Number) mem.get("first_visible_id")).longValue() || !"NORMAL".equals(m.get("status")) || "SYSTEM".equals(m.get("msg_type"))) throw new IllegalArgumentException("该消息不能收藏");
    String type = String.valueOf(m.get("msg_type")), content = String.valueOf(m.get("content"));
    String title = switch (type) { case "TEXT" -> content.length() > 50 ? content.substring(0, 50) + "…" : content; case "IMAGE", "FILE" -> jsonField(content, "name"); default -> jsonField(content, "name"); };
    String source = ("GROUP".equals(mem.get("conv_type")) ? groupName(((Number) mem.get("dept_id")).longValue()) : "私聊") + " · " + (m.get("sender_name") == null ? "" : m.get("sender_name"));
    Long fileId = m.get("file_id") == null ? null : ((Number) m.get("file_id")).longValue();
    int n = db.update("INSERT IGNORE INTO chat_favorite(user_id,message_id,fav_type,title,snapshot,file_id,source_name) VALUES(?,?,?,?,?,?,?)", u.id(), messageId, type, title, content, fileId, source);
    if (n == 0) throw new IllegalArgumentException("已经收藏过这条消息");
    if (fileId != null) db.update("UPDATE chat_file SET ref_count=ref_count+1 WHERE id=?", fileId);
    return Map.of("ok", true);
  }

  private String groupName(long deptId) { List<String> n = db.queryForList("SELECT name FROM department WHERE id=?", String.class, deptId); return n.isEmpty() ? "群聊" : n.get(0); }

  @Transactional
  public Map<String, Object> unfavorite(SessionUser u, long favId) {
    List<Map<String, Object>> r = db.queryForList("SELECT file_id FROM chat_favorite WHERE id=? AND user_id=?", favId, u.id());
    if (r.isEmpty()) throw new IllegalArgumentException("收藏不存在");
    db.update("DELETE FROM chat_favorite WHERE id=? AND user_id=?", favId, u.id());
    if (r.get(0).get("file_id") != null) release(((Number) r.get(0).get("file_id")).longValue());
    return Map.of("ok", true);
  }

  public Map<String, Object> favorites(SessionUser u, String type, String keyword, int page, int size) {
    StringBuilder w = new StringBuilder("user_id=?");
    List<Object> a = new ArrayList<>(List.of(u.id()));
    if (type != null && !type.isBlank() && !"ALL".equals(type)) { w.append(" AND fav_type=?"); a.add(type); }
    if (keyword != null && !keyword.isBlank()) { w.append(" AND title LIKE ?"); a.add("%" + keyword.trim() + "%"); }
    Integer total = db.queryForObject("SELECT COUNT(*) FROM chat_favorite WHERE " + w, Integer.class, a.toArray());
    size = Math.max(1, Math.min(size, 50)); page = Math.max(1, page);
    a.add(size); a.add((page - 1) * size);
    List<Map<String, Object>> rows = db.queryForList("SELECT id,message_id messageId,fav_type type,title,CASE WHEN fav_type='TEXT' THEN snapshot ELSE NULL END content,file_id IS NOT NULL hasFile,source_name source,created_at createdAt FROM chat_favorite WHERE " + w + " ORDER BY id DESC LIMIT ? OFFSET ?", a.toArray());
    return Map.of("items", rows, "total", total == null ? 0 : total, "page", page, "size", size);
  }

  // ---------------------------------------------------------------- 工具与演示数据
  private String userName(long id) {
    List<String> n = db.queryForList("SELECT COALESCE(NULLIF(real_name,''),username) FROM sys_user WHERE id=?", String.class, id);
    return n.isEmpty() ? "用户" + id : n.get(0);
  }

  /** 演示数据：仓储部群里放几条文字、一张小图片和一个位置，只在第一次启动时写入。 */
  @Transactional
  public void seedDemo() {
    Integer done = db.queryForObject("SELECT COUNT(*) FROM role_permission_migration WHERE migration_key='demo-chat-v1'", Integer.class);
    if (done != null && done > 0) return;
    List<Long> ck = db.queryForList("SELECT id FROM department WHERE code='CK'", Long.class);
    List<Map<String, Object>> mgr = db.queryForList("SELECT id,username,real_name,role FROM sys_user WHERE username IN ('manager','operator')");
    if (ck.isEmpty() || mgr.size() < 2) return;
    long conv = ensureDeptGroup(ck.get(0));
    SessionUser m = null, o = null;
    for (Map<String, Object> r : mgr) {
      SessionUser su = new SessionUser(((Number) r.get("id")).longValue(), String.valueOf(r.get("username")), String.valueOf(r.get("real_name")), String.valueOf(r.get("role")), false);
      if ("manager".equals(r.get("username"))) m = su; else o = su;
    }
    try {
      insert(m, conv, "TEXT", "各位好，本周三上午 10 点在上海中心仓盘点，请提前整理好入库单据。", null, "demo-1");
      insert(o, conv, "TEXT", "收到，我会提前把在途采购单的入库情况核对一遍。", null, "demo-2");
      BufferedImage img = new BufferedImage(240, 140, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = img.createGraphics();
      g.setPaint(new java.awt.GradientPaint(0, 0, new java.awt.Color(0x4F8CFF), 240, 140, new java.awt.Color(0xA8E6CF)));
      g.fillRect(0, 0, 240, 140);
      g.setColor(java.awt.Color.WHITE); g.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 22)); g.drawString("DEMO", 88, 78);
      g.dispose();
      byte[] png = encode(img, "png");
      long fid = storeImage(png, "png");
      insert(o, conv, "IMAGE", json.writeValueAsString(Map.of("name", "货架示意图.png", "size", png.length)), fid, "demo-3");
      insert(m, conv, "LOCATION", json.writeValueAsString(Map.of("name", "上海中心仓", "address", "上海市浦东新区（演示地址）")), null, "demo-4");
      db.update("INSERT IGNORE INTO role_permission_migration(migration_key) VALUES('demo-chat-v1')");
    } catch (IOException e) { throw new IllegalStateException(e); }
  }
}
