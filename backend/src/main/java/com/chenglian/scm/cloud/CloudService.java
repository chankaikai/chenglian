package com.chenglian.scm.cloud;

import com.chenglian.scm.chat.ChatAudit;
import com.chenglian.scm.chat.ChatService;
import com.chenglian.scm.chat.SessionUser;
import com.chenglian.scm.security.CurrentUser;
import java.io.IOException;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 云上云：每个用户一个私人网盘。
 * 存储：文件内容放在 {scm.upload-dir}/chat-files（与聊天文件共用目录，按 SHA-256 去重，ref_count 记引用），
 * 数据库只存目录树（cloud_folder）、文件条目（cloud_file）和配额覆盖值（cloud_quota）。
 * 配额只是一个上限，不预先分配磁盘；已用空间由 cloud_file 实时累加，随上传逐步增长、随删除回收。
 */
@Service
public class CloudService {
  static final long FILE_MAX = 100L * 1024 * 1024;
  static final int AUTO_RELEASE_DAYS = 7;
  static final int MAX_FOLDERS = 500, MAX_DEPTH = 8;

  private final JdbcTemplate db;
  private final ChatService files;
  private final ChatAudit audit;
  private final com.chenglian.scm.system.service.UserPurgeService purger;
  private final long defaultQuota;
  private final long deptQuota;

  public CloudService(JdbcTemplate db, ChatService files, ChatAudit audit, com.chenglian.scm.system.service.UserPurgeService purger, @Value("${scm.cloud.default-quota-gb:20}") long defaultGb, @Value("${scm.cloud.dept-quota-gb:50}") long deptGb) {
    this.db = db; this.files = files; this.audit = audit; this.purger = purger; this.defaultQuota = defaultGb * 1024L * 1024 * 1024; this.deptQuota = deptGb * 1024L * 1024 * 1024;
  }

  // ---------------------------------------------------------------- 配额
  public long quotaOf(long userId) {
    List<Long> r = db.queryForList("SELECT quota_bytes FROM cloud_quota WHERE user_id=?", Long.class, userId);
    return r.isEmpty() ? (userId < 0 ? deptQuota : defaultQuota) : r.get(0);   // 负数 ID 是部门空间
  }

  public long usedOf(long userId) {
    Long v = db.queryForObject("SELECT COALESCE(SUM(size_bytes),0) FROM cloud_file WHERE user_id=?", Long.class, userId);
    return v == null ? 0 : v;
  }

  void active(long userId) {
    if (userId < 0) return;   // 部门空间没有账号状态
    Integer n = db.queryForObject("SELECT COUNT(*) FROM sys_user WHERE id=? AND status=1", Integer.class, userId);
    if (n == null || n == 0) throw new AccessDeniedException("账号已停用，云上云空间不可用");
  }

  void ensureRoom(long userId, long add) {
    if (usedOf(userId) + add > quotaOf(userId)) throw new IllegalArgumentException("云上云空间不足，请清理文件或联系管理员调整容量");
  }

  public Map<String, Object> overview(SessionUser u) {
    active(u.id());
    long quota = quotaOf(u.id()), used = usedOf(u.id());
    return Map.of("quota", quota, "used", used, "available", Math.max(0, quota - used));
  }

  // ---------------------------------------------------------------- 目录
  Map<String, Object> folder(long userId, long id) {
    List<Map<String, Object>> r = db.queryForList("SELECT id,parent_id,name FROM cloud_folder WHERE id=? AND user_id=?", id, userId);
    if (r.isEmpty()) throw new IllegalArgumentException("文件夹不存在");
    return r.get(0);
  }

  Map<String, Object> fileRow(long userId, long id) {
    List<Map<String, Object>> r = db.queryForList("SELECT id,folder_id,name,ext,size_bytes,chat_file_id,source_conv_id FROM cloud_file WHERE id=? AND user_id=?", id, userId);
    if (r.isEmpty()) throw new IllegalArgumentException("文件不存在");
    return r.get(0);
  }

  private static Long nullableId(Object o) { return o == null ? null : ((Number) o).longValue(); }

  private int depth(long userId, Long folderId) {
    int d = 0; Long cur = folderId;
    while (cur != null && d < 20) { d++; cur = nullableId(folder(userId, cur).get("parent_id")); }
    return d;
  }

  public Map<String, Object> list(SessionUser u, Long folderId, String keyword, int page, int size) {
    active(u.id());
    if (folderId != null) folder(u.id(), folderId);
    List<Map<String, Object>> crumbs = new ArrayList<>();
    Long cur = folderId;
    while (cur != null && crumbs.size() < 20) { Map<String, Object> f = folder(u.id(), cur); crumbs.add(0, Map.of("id", f.get("id"), "name", f.get("name"))); cur = nullableId(f.get("parent_id")); }
    String k = keyword == null ? "" : keyword.trim();
    boolean search = !k.isEmpty();
    String like = "%" + k.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    List<Map<String, Object>> folders = search
        ? db.queryForList("SELECT id,name,created_at createdAt FROM cloud_folder WHERE user_id=? AND name LIKE ? AND (parent_id IS NULL OR parent_id<>-1) ORDER BY name LIMIT 100", u.id(), like)
        : db.queryForList("SELECT id,name,created_at createdAt,(SELECT COUNT(*) FROM cloud_file f WHERE f.folder_id=cloud_folder.id) fileCount FROM cloud_folder WHERE user_id=? AND parent_id <=> ? ORDER BY name", u.id(), folderId);
    size = Math.max(1, Math.min(size, 100)); page = Math.max(1, page);
    String where = search ? "user_id=? AND name LIKE ? AND (folder_id IS NULL OR folder_id<>-1)" : "user_id=? AND folder_id <=> ?";
    Object arg = search ? like : folderId;
    Integer total = db.queryForObject("SELECT COUNT(*) FROM cloud_file WHERE " + where, Integer.class, u.id(), arg);
    List<Map<String, Object>> items = db.queryForList("SELECT id,folder_id folderId,name,ext,size_bytes size,source_conv_id sourceConvId,created_at createdAt FROM cloud_file WHERE " + where + " ORDER BY id DESC LIMIT ? OFFSET ?", u.id(), arg, size, (page - 1) * size);
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("breadcrumb", crumbs); out.put("folders", folders); out.put("items", items); out.put("total", total == null ? 0 : total); out.put("page", page); out.put("size", size);
    out.putAll(overview(u));
    return out;
  }

  /** 选择保存位置用：我的全部文件夹（扁平，前端自己拼树）。 */
  public List<Map<String, Object>> allFolders(SessionUser u) {
    active(u.id());
    return db.queryForList("SELECT id,parent_id parentId,name FROM cloud_folder WHERE user_id=? ORDER BY name", u.id());
  }

  private static String cleanName(String n, boolean file) {
    String s = n == null ? "" : n.replace('\\', '/');
    s = s.substring(s.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}:*?\"<>|]", "").trim();
    if (s.isEmpty()) throw new IllegalArgumentException("名称不能为空");
    int max = file ? 150 : 100;
    if (s.length() > max) {
      String e = file && s.contains(".") ? s.substring(s.lastIndexOf('.')) : "";
      s = s.substring(0, max - e.length()) + e;
    }
    return s;
  }

  static String extOf(String name) {
    int i = name.lastIndexOf('.');
    String e = i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    return e.length() > 10 ? e.substring(0, 10) : e;
  }

  boolean folderNameTaken(long userId, Long parent, String name, Long exceptId) {
    Integer n = db.queryForObject("SELECT COUNT(*) FROM cloud_folder WHERE user_id=? AND parent_id <=> ? AND name=? AND (? IS NULL OR id<>?)", Integer.class, userId, parent, name, exceptId, exceptId);
    return n != null && n > 0;
  }

  private boolean fileNameTaken(long userId, Long folder, String name, Long exceptId) {
    Integer n = db.queryForObject("SELECT COUNT(*) FROM cloud_file WHERE user_id=? AND folder_id <=> ? AND name=? AND (? IS NULL OR id<>?)", Integer.class, userId, folder, name, exceptId, exceptId);
    return n != null && n > 0;
  }

  /** 同名自动改成「名称 (1).ext」。 */
  String uniqueFileName(long userId, Long folder, String name) {
    if (!fileNameTaken(userId, folder, name, null)) return name;
    int dot = name.lastIndexOf('.');
    String base = dot > 0 ? name.substring(0, dot) : name, ext = dot > 0 ? name.substring(dot) : "";
    for (int i = 1; i < 1000; i++) { String c = base + " (" + i + ")" + ext; if (!fileNameTaken(userId, folder, c, null)) return c.length() > 150 ? c.substring(c.length() - 150) : c; }
    throw new IllegalArgumentException("同名文件过多，请先重命名");
  }

  @Transactional
  public Map<String, Object> createFolder(SessionUser u, Long parentId, String rawName) {
    active(u.id());
    String name = cleanName(rawName, false);
    if (parentId != null) folder(u.id(), parentId);
    if (depth(u.id(), parentId) >= MAX_DEPTH) throw new IllegalArgumentException("文件夹最多嵌套 " + MAX_DEPTH + " 层");
    Integer cnt = db.queryForObject("SELECT COUNT(*) FROM cloud_folder WHERE user_id=?", Integer.class, u.id());
    if (cnt != null && cnt >= MAX_FOLDERS) throw new IllegalArgumentException("文件夹数量已达上限 " + MAX_FOLDERS);
    if (folderNameTaken(u.id(), parentId, name, null)) throw new IllegalArgumentException("该位置已有同名文件夹");
    db.update("INSERT INTO cloud_folder(user_id,parent_id,name) VALUES(?,?,?)", u.id(), parentId, name);
    return Map.of("id", db.queryForObject("SELECT LAST_INSERT_ID()", Long.class));
  }

  @Transactional
  public Map<String, Object> renameFolder(SessionUser u, long id, String rawName) {
    active(u.id());
    Map<String, Object> f = folder(u.id(), id);
    String name = cleanName(rawName, false);
    if (folderNameTaken(u.id(), nullableId(f.get("parent_id")), name, id)) throw new IllegalArgumentException("该位置已有同名文件夹");
    db.update("UPDATE cloud_folder SET name=? WHERE id=? AND user_id=?", name, id, u.id());
    return Map.of("ok", true);
  }

  @Transactional
  public Map<String, Object> renameFile(SessionUser u, long id, String rawName) {
    active(u.id());
    Map<String, Object> f = fileRow(u.id(), id);
    String name = cleanName(rawName, true);
    if (fileNameTaken(u.id(), nullableId(f.get("folder_id")), name, id)) throw new IllegalArgumentException("该位置已有同名文件");
    db.update("UPDATE cloud_file SET name=?,ext=? WHERE id=? AND user_id=?", name, extOf(name), id, u.id());
    return Map.of("ok", true);
  }

  // ---------------------------------------------------------------- 上传、保存
  @Transactional
  public Map<String, Object> upload(SessionUser u, Long folderId, MultipartFile file) throws IOException {
    active(u.id());
    if (folderId != null) folder(u.id(), folderId);
    if (file == null || file.isEmpty()) throw new IllegalArgumentException("请选择要上传的文件");
    if (file.getSize() > FILE_MAX) throw new IllegalArgumentException("单个文件不能超过 100MB");
    ensureRoom(u.id(), file.getSize());
    String name = cleanName(file.getOriginalFilename(), true);
    byte[] bytes = file.getBytes();
    long fid = files.storeRaw(bytes, extOf(name));
    String finalName = uniqueFileName(u.id(), folderId, name);
    db.update("INSERT INTO cloud_file(user_id,folder_id,name,ext,size_bytes,chat_file_id) VALUES(?,?,?,?,?,?)", u.id(), folderId, finalName, extOf(finalName), bytes.length, fid);
    return Map.of("name", finalName);
  }

  /** 把聊天里的文件消息（或我的收藏）存进云上云；记录来源会话，清空聊天记录时可以一并删除。 */
  @Transactional
  public Map<String, Object> saveFromChat(SessionUser u, long messageId, Long folderId, Long convId) {
    active(u.id());
    if (folderId != null) folder(u.id(), folderId);
    ChatService.FileRef ref = files.resolveFile(u, messageId);
    long size = ref.size();
    ensureRoom(u.id(), size);
    String name = cleanName(ref.name().isEmpty() ? "file" : ref.name(), true);
    String finalName = uniqueFileName(u.id(), folderId, name);
    files.retain(ref.fileId());
    List<Long> conv = db.queryForList("SELECT conversation_id FROM chat_message WHERE id=?", Long.class, messageId);
    db.update("INSERT INTO cloud_file(user_id,folder_id,name,ext,size_bytes,chat_file_id,source_conv_id) VALUES(?,?,?,?,?,?,?)", u.id(), folderId, finalName, extOf(finalName), size, ref.fileId(), conv.isEmpty() ? null : conv.get(0));
    return Map.of("name", finalName);
  }

  // ---------------------------------------------------------------- 复制、移动、删除
  List<Long> descendants(long userId, long folderId) {
    Map<Long, List<Long>> kids = new HashMap<>();
    for (Map<String, Object> f : db.queryForList("SELECT id,parent_id FROM cloud_folder WHERE user_id=? AND parent_id IS NOT NULL", userId))
      kids.computeIfAbsent(((Number) f.get("parent_id")).longValue(), k -> new ArrayList<>()).add(((Number) f.get("id")).longValue());
    List<Long> out = new ArrayList<>(); Deque<Long> q = new ArrayDeque<>(List.of(folderId));
    while (!q.isEmpty()) { long c = q.poll(); out.add(c); for (Long k : kids.getOrDefault(c, List.of())) q.add(k); }
    return out;
  }

  @Transactional
  public Map<String, Object> move(SessionUser u, List<Long> fileIds, List<Long> folderIds, Long target) {
    active(u.id());
    if (target != null) folder(u.id(), target);
    for (Long id : folderIds) {
      Map<String, Object> f = folder(u.id(), id);
      if (target != null && descendants(u.id(), id).contains(target)) throw new IllegalArgumentException("不能把文件夹移动到它自己或它的子文件夹里");
      if (Objects.equals(nullableId(f.get("parent_id")), target)) continue;
      if (folderNameTaken(u.id(), target, String.valueOf(f.get("name")), id)) throw new IllegalArgumentException("目标位置已有同名文件夹「" + f.get("name") + "」");
      if (depth(u.id(), target) + 1 > MAX_DEPTH) throw new IllegalArgumentException("移动后嵌套层数超过 " + MAX_DEPTH + " 层");
      db.update("UPDATE cloud_folder SET parent_id=? WHERE id=? AND user_id=?", target, id, u.id());
    }
    for (Long id : fileIds) {
      Map<String, Object> f = fileRow(u.id(), id);
      if (Objects.equals(nullableId(f.get("folder_id")), target)) continue;
      String name = uniqueFileName(u.id(), target, String.valueOf(f.get("name")));
      db.update("UPDATE cloud_file SET folder_id=?,name=? WHERE id=? AND user_id=?", target, name, id, u.id());
    }
    return Map.of("ok", true);
  }

  @Transactional
  public Map<String, Object> copy(SessionUser u, List<Long> fileIds, Long target) {
    active(u.id());
    if (target != null) folder(u.id(), target);
    long total = 0;
    for (Long id : fileIds) total += ((Number) fileRow(u.id(), id).get("size_bytes")).longValue();
    ensureRoom(u.id(), total);
    for (Long id : fileIds) {
      Map<String, Object> f = fileRow(u.id(), id);
      String name = uniqueFileName(u.id(), target, String.valueOf(f.get("name")));
      files.retain(((Number) f.get("chat_file_id")).longValue());
      db.update("INSERT INTO cloud_file(user_id,folder_id,name,ext,size_bytes,chat_file_id,source_conv_id) VALUES(?,?,?,?,?,?,?)", u.id(), target, name, f.get("ext"), f.get("size_bytes"), f.get("chat_file_id"), f.get("source_conv_id"));
    }
    return Map.of("ok", true);
  }

  @Transactional
  public Map<String, Object> delete(SessionUser u, List<Long> fileIds, List<Long> folderIds) {
    active(u.id());
    Set<Long> folders = new LinkedHashSet<>();
    for (Long id : folderIds) { folder(u.id(), id); folders.addAll(descendants(u.id(), id)); }
    List<Long> removeFiles = new ArrayList<>();
    for (Long id : fileIds) { fileRow(u.id(), id); removeFiles.add(id); }
    for (Long fo : folders) removeFiles.addAll(db.queryForList("SELECT id FROM cloud_file WHERE user_id=? AND folder_id=?", Long.class, u.id(), fo));
    int n = removeFiles.size();
    removeFileRows(u.id(), new LinkedHashSet<>(removeFiles));
    for (Long fo : folders) db.update("DELETE FROM cloud_folder WHERE id=? AND user_id=?", fo, u.id());
    return Map.of("files", n, "folders", folders.size());
  }

  private void removeFileRows(long userId, Set<Long> ids) {
    for (Long id : ids) {
      List<Long> cf = db.queryForList("SELECT chat_file_id FROM cloud_file WHERE id=? AND user_id=?", Long.class, id, userId);
      if (cf.isEmpty()) continue;
      db.update("DELETE FROM cloud_file WHERE id=? AND user_id=?", id, userId);
      files.releaseFile(cf.get(0));
    }
  }

  /** 清空聊天记录时可选：删掉云上云里“从该会话保存”的文件。 */
  @Transactional
  public int deleteFromConversation(long userId, long convId) {
    List<Long> ids = db.queryForList("SELECT id FROM cloud_file WHERE user_id=? AND source_conv_id=?", Long.class, userId, convId);
    removeFileRows(userId, new LinkedHashSet<>(ids));
    return ids.size();
  }

  // ---------------------------------------------------------------- 下载、预览
  public ChatService.Download content(SessionUser u, long id) throws IOException {
    active(u.id());
    Map<String, Object> f = fileRow(u.id(), id);
    return files.readStored(((Number) f.get("chat_file_id")).longValue(), String.valueOf(f.get("name")));
  }

  // ---------------------------------------------------------------- 管理员：配额与释放
  public Map<String, Object> adminUsers(SessionUser actor, String keyword, int page, int size) {
    mustAdmin(actor);
    releaseOrphans();
    String k = "%" + (keyword == null ? "" : keyword.trim()) + "%";
    size = Math.max(1, Math.min(size, 100)); page = Math.max(1, page);
    Integer total = db.queryForObject("SELECT COUNT(*) FROM sys_user WHERE username LIKE ? OR real_name LIKE ?", Integer.class, k, k);
    List<Map<String, Object>> rows = db.queryForList("SELECT u.id,u.username,u.real_name realName,u.status,COALESCE((SELECT SUM(size_bytes) FROM cloud_file f WHERE f.user_id=u.id),0) used,COALESCE((SELECT quota_bytes FROM cloud_quota q WHERE q.user_id=u.id),?) quota,(SELECT COUNT(*) FROM cloud_file f WHERE f.user_id=u.id) fileCount FROM sys_user u WHERE u.username LIKE ? OR u.real_name LIKE ? ORDER BY u.id LIMIT ? OFFSET ?", defaultQuota, k, k, size, (page - 1) * size);
    return Map.of("items", rows, "total", total == null ? 0 : total, "page", page, "size", size, "defaultQuota", defaultQuota);
  }

  private void mustAdmin(SessionUser a) { if (!CurrentUser.has("ADMIN")) throw new AccessDeniedException("只有管理员可以管理云上云空间"); }

  @Transactional
  public Map<String, Object> setQuota(SessionUser actor, long userId, double gb) {
    mustAdmin(actor);
    if (Double.isNaN(gb) || gb < 0.1 || gb > 1024) throw new IllegalArgumentException("容量需在 0.1GB 到 1024GB 之间");
    Integer ex = db.queryForObject("SELECT COUNT(*) FROM sys_user WHERE id=?", Integer.class, userId);
    if (ex == null || ex == 0) throw new IllegalArgumentException("用户不存在");
    long bytes = Math.round(gb * 1024 * 1024 * 1024);
    if (usedOf(userId) > bytes) throw new IllegalArgumentException("该用户已使用的空间超过新容量，请先让其清理文件或设置更大的容量");
    db.update("INSERT INTO cloud_quota(user_id,quota_bytes) VALUES(?,?) ON DUPLICATE KEY UPDATE quota_bytes=VALUES(quota_bytes)", userId, bytes);
    audit.log(actor.id(), "UPDATE", "CLOUD", userId, "将用户 " + userId + " 的云上云容量调整为 " + gb + " GB");
    return Map.of("ok", true);
  }

  /** 释放已停用用户的云空间（用户本人不可访问；释放后文件引用归还，磁盘文件在无人引用时删除）。 */
  @Transactional
  public Map<String, Object> releaseSpace(SessionUser actor, long userId) {
    mustAdmin(actor);
    List<Integer> st = db.queryForList("SELECT status FROM sys_user WHERE id=?", Integer.class, userId);
    if (!st.isEmpty() && st.get(0) == 1) throw new IllegalArgumentException("只有已停用的用户才能释放云空间");
    int n = releaseUser(userId);
    audit.log(actor.id(), "DELETE", "CLOUD", userId, "释放了用户 " + userId + " 的云上云空间，共 " + n + " 个文件");
    return Map.of("released", n);
  }

  @Transactional
  public int releaseUser(long userId) {
    List<Long> ids = db.queryForList("SELECT id FROM cloud_file WHERE user_id=?", Long.class, userId);
    removeFileRows(userId, new LinkedHashSet<>(ids));
    db.update("DELETE FROM cloud_folder WHERE user_id=?", userId);
    db.update("DELETE FROM cloud_quota WHERE user_id=?", userId);
    return ids.size();
  }

  /** 用户记录已被删除（例如数据库层面清理）时，其云空间自动回收。 */
  @Transactional
  public void releaseOrphans() {
    for (Long uid : db.queryForList("SELECT DISTINCT user_id FROM (SELECT user_id FROM cloud_file UNION SELECT user_id FROM cloud_folder UNION SELECT user_id FROM cloud_quota) t WHERE user_id > 0 AND user_id NOT IN (SELECT id FROM sys_user)", Long.class)) releaseUser(uid);
  }

  /** 离职（停用）用户的云空间：停用满 7 天后自动释放；期间管理员可手动释放，重新启用则取消倒计时。 */
  @Scheduled(initialDelay = 90000, fixedDelay = 3600000)
  public void autoRelease() {
    try { sweepResigned(); } catch (RuntimeException e) { /* 表尚未就绪等情况下下一轮再试 */ }
  }

  @Transactional
  public void sweepResigned() {
    db.execute("CREATE TABLE IF NOT EXISTS cloud_release_queue (user_id BIGINT PRIMARY KEY, since DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP)");
    db.update("DELETE FROM cloud_release_queue WHERE user_id IN (SELECT id FROM sys_user WHERE status=1)");
    db.update("INSERT IGNORE INTO cloud_release_queue(user_id) SELECT u.id FROM sys_user u WHERE u.status<>1 AND (EXISTS(SELECT 1 FROM cloud_file f WHERE f.user_id=u.id) OR EXISTS(SELECT 1 FROM cloud_folder d WHERE d.user_id=u.id))");
    for (Long uid : db.queryForList("SELECT user_id FROM cloud_release_queue WHERE since < DATE_SUB(NOW(), INTERVAL " + AUTO_RELEASE_DAYS + " DAY)", Long.class)) {
      int n = releaseUser(uid);
      db.update("DELETE FROM cloud_release_queue WHERE user_id=?", uid);
      audit.log(null, "DELETE", "CLOUD", uid, "用户停用满 " + AUTO_RELEASE_DAYS + " 天，系统自动释放其云上云空间，共 " + n + " 个文件");
    }
    purger.purgeGoneClean(); // 已销户且云空间已清空的离职人员，自动删除账号
  }

  /** 命令提示框 reset-cloudservice-all：清空所有用户的云上云文件，不可恢复。返回被删除的文件数。 */
  @Transactional
  public int releaseAll() {
    int n = 0;
    for (Long uid : db.queryForList("SELECT DISTINCT user_id FROM (SELECT user_id FROM cloud_file UNION SELECT user_id FROM cloud_folder UNION SELECT user_id FROM cloud_quota) t", Long.class)) n += releaseUser(uid);
    db.update("DELETE FROM cloud_release_queue");
    return n;
  }
}
