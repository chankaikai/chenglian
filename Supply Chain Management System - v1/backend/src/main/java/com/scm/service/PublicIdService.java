package com.scm.service;

import com.scm.security.SessionUser;
import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 个人 ID：全系统唯一（不区分大小写，显示保留输入的大小写）。
 * 自动生成 8 到 12 位且同时含小写字母和数字；用户修改为 6 到 20 位英文字母加数字；每 30 个自然日只能改一次；
 * 旧 ID 释放后冻结 30 天；管理员代改不受 30 天限制，但同样要唯一且不能用冻结中的 ID。
 */
@Service
public class PublicIdService {
  public static final int FREEZE_DAYS = 30, CHANGE_INTERVAL_DAYS = 30;
  private static final Set<String> RESERVED = Set.of("admin", "system", "root", "manager", "operator");
  private static final Pattern FORMAT = Pattern.compile("^[A-Za-z0-9]{6,20}$");
  private static final String LOWER = "abcdefghijklmnopqrstuvwxyz", DIGITS = "0123456789";
  private final SecureRandom random = new SecureRandom();
  private final JdbcTemplate db;
  private final AuditLogger audit;

  public PublicIdService(JdbcTemplate db, AuditLogger audit) { this.db = db; this.audit = audit; }

  public String generate() {
    for (int i = 0; i < 100; i++) {
      int len = 8 + random.nextInt(5);
      StringBuilder sb = new StringBuilder();
      sb.append(LOWER.charAt(random.nextInt(LOWER.length()))).append(DIGITS.charAt(random.nextInt(DIGITS.length())));
      String pool = LOWER + DIGITS;
      while (sb.length() < len) sb.append(pool.charAt(random.nextInt(pool.length())));
      char[] chars = sb.toString().toCharArray();
      for (int k = chars.length - 1; k > 0; k--) { int j = random.nextInt(k + 1); char t = chars[k]; chars[k] = chars[j]; chars[j] = t; }
      String candidate = new String(chars);
      if (isAvailable(candidate, null)) return candidate;
    }
    throw new IllegalStateException("无法生成唯一的个人 ID，请重试");
  }

  public void backfill() {
    for (Long id : db.queryForList("SELECT id FROM sys_user WHERE public_id IS NULL", Long.class)) assign(id);
  }

  @Transactional
  public void assign(long userId) {
    String id = generate();
    db.update("UPDATE sys_user SET public_id=?,public_id_key=? WHERE id=? AND public_id IS NULL", id, id.toLowerCase(), userId);
  }

  public void validate(String id) {
    if (id == null || !FORMAT.matcher(id).matches()) throw new IllegalArgumentException("个人 ID 需为 6 到 20 位，只能使用英文字母和数字，不能含中文、空格、符号、下划线或减号");
    if (!id.chars().anyMatch(Character::isLetter) || !id.chars().anyMatch(Character::isDigit)) throw new IllegalArgumentException("个人 ID 必须同时包含字母和数字");
    if (RESERVED.contains(id.toLowerCase())) throw new IllegalArgumentException("该个人 ID 为系统保留词，请换一个");
  }

  /** 未被占用、未被冻结、不是保留词。selfId 用于允许“只改大小写”。 */
  public boolean isAvailable(String id, Long selfId) {
    String key = id.toLowerCase();
    if (RESERVED.contains(key)) return false;
    Integer used = db.queryForObject("SELECT COUNT(*) FROM sys_user WHERE public_id_key=? AND (? IS NULL OR id<>?)", Integer.class, key, selfId, selfId);
    if (used != null && used > 0) return false;
    Integer frozen = db.queryForObject("SELECT COUNT(*) FROM user_public_id_history WHERE LOWER(old_public_id)=? AND frozen_until>NOW()", Integer.class, key);
    return frozen == null || frozen == 0;
  }

  /** 用户本人或管理员修改。 */
  @Transactional
  public Map<String, Object> change(SessionUser actor, long targetId, String newId) {
    boolean self = actor.id() == targetId, admin = "ADMIN".equals(actor.role());
    if (!self && !admin) throw new AccessDeniedException("只有管理员可以修改他人的个人 ID");
    String wanted = newId == null ? "" : newId.trim();
    validate(wanted);
    List<Map<String, Object>> rows = db.queryForList("SELECT public_id,public_id_key,public_id_changed_at,COALESCE(real_name,username) n,"
        + "(CURDATE()<DATE_ADD(DATE(public_id_changed_at),INTERVAL " + CHANGE_INTERVAL_DAYS + " DAY)) limited,DATE_FORMAT(DATE_ADD(DATE(public_id_changed_at),INTERVAL " + CHANGE_INTERVAL_DAYS + " DAY),'%Y-%m-%d') next_at FROM sys_user WHERE id=? FOR UPDATE", targetId);
    if (rows.isEmpty()) throw new IllegalArgumentException("用户不存在");
    Map<String, Object> cur = rows.get(0);
    if (self && cur.get("public_id_changed_at") != null && cur.get("limited") != null && ((Number) cur.get("limited")).intValue() == 1)
      throw new IllegalArgumentException("每 30 个自然日只能修改一次个人 ID，下次可修改时间：" + cur.get("next_at"));
    if (!isAvailable(wanted, targetId)) throw new IllegalArgumentException("该个人 ID 已被占用、正在冻结期或为保留词");
    String old = cur.get("public_id") == null ? null : String.valueOf(cur.get("public_id"));
    try {
      if (self) db.update("UPDATE sys_user SET public_id=?,public_id_key=?,public_id_changed_at=NOW() WHERE id=?", wanted, wanted.toLowerCase(), targetId);
      else db.update("UPDATE sys_user SET public_id=?,public_id_key=? WHERE id=?", wanted, wanted.toLowerCase(), targetId);
    } catch (DuplicateKeyException e) { throw new IllegalArgumentException("该个人 ID 已被占用"); }
    db.update("INSERT INTO user_public_id_history(user_id,old_public_id,new_public_id,changed_by,frozen_until) VALUES(?,?,?,?,DATE_ADD(NOW(),INTERVAL " + FREEZE_DAYS + " DAY))", targetId, old, wanted, actor.id());
    audit.log(actor.id(), "PUBLIC_ID_CHANGE", "USER", targetId, AuditLogger.roleLabel(actor.role()) + (actor.realName() == null ? actor.username() : actor.realName()) + (self ? "修改了自己的个人 ID" : "代为修改了用户「" + cur.get("n") + "」的个人 ID") + "：" + (old == null ? "（空）" : old) + " → " + wanted + "，旧 ID 冻结 " + FREEZE_DAYS + " 天");
    return status(targetId);
  }

  /** 当前 ID 与下次可修改时间（普通用户只看这些）。 */
  public Map<String, Object> status(long userId) {
    Map<String, Object> r = db.queryForMap("SELECT public_id,public_id_changed_at,(CURDATE()<DATE_ADD(DATE(public_id_changed_at),INTERVAL " + CHANGE_INTERVAL_DAYS + " DAY)) limited,DATE_FORMAT(DATE_ADD(DATE(public_id_changed_at),INTERVAL " + CHANGE_INTERVAL_DAYS + " DAY),'%Y-%m-%d') next_at FROM sys_user WHERE id=?", userId);
    Map<String, Object> out = new LinkedHashMap<>();
    boolean limited = r.get("public_id_changed_at") != null && r.get("limited") != null && ((Number) r.get("limited")).intValue() == 1;
    out.put("publicId", r.get("public_id")); out.put("canChange", !limited); out.put("nextChangeAt", limited ? r.get("next_at") : null);
    return out;
  }

  public List<Map<String, Object>> history(SessionUser actor, long userId) {
    if (!"ADMIN".equals(actor.role())) throw new AccessDeniedException("个人 ID 修改记录只有管理员可以查看");
    return db.queryForList("SELECT h.id,h.old_public_id,h.new_public_id,COALESCE(c.real_name,c.username,'未知用户') changed_by_name,h.changed_at,h.frozen_until FROM user_public_id_history h LEFT JOIN sys_user c ON c.id=h.changed_by WHERE h.user_id=? ORDER BY h.id DESC LIMIT 200", userId);
  }

  /** 个人信息页（只读）：不含身份证号，手机号打码，多个部门全部列出。 */
  public Map<String, Object> overview(long userId) {
    Map<String, Object> u = db.queryForMap("SELECT id,username,real_name,employee_no,job_title,phone,avatar_url,role,(SELECT r.name FROM sys_role r WHERE r.code=COALESCE(NULLIF(sys_user.role_code,''),sys_user.role)) role_name,status FROM sys_user WHERE id=?", userId);
    Map<String, Object> out = new LinkedHashMap<>(u);
    out.put("phone", AuditLogger.maskPhone((String) u.get("phone")));
    out.put("departments", db.queryForList("SELECT d.id,d.name FROM user_department ud JOIN department d ON d.id=ud.dept_id WHERE ud.user_id=? ORDER BY d.id", userId));
    out.putAll(status(userId));
    out.put("demoAccount", Set.of("admin", "manager", "operator").contains(String.valueOf(u.get("username"))));
    return out;
  }
}
