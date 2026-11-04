package com.scm.service;

import com.scm.security.SessionUser;
import java.util.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 角色管理。每个角色有一个“权限模板”（管理员、经理、业务员三选一），决定它的层级（谁能管理谁、能做哪类审批等），
 * 创建时按模板复制一份权限，之后可单独调整。用户表里 role 列保存层级，role_code 列保存具体角色。
 */
@Service
public class RoleService {
  private static final List<String> BASES = List.of("ADMIN", "MANAGER", "OPERATOR");
  private final JdbcTemplate db;
  private final AuditLogger audit;
  public RoleService(JdbcTemplate db, AuditLogger audit) { this.db = db; this.audit = audit; }

  /** 角色编码对应的层级；角色不存在或已停用时拒绝。 */
  public String baseOf(String code) {
    List<String> r = db.queryForList("SELECT base_role FROM sys_role WHERE code=? AND status=1", String.class, code);
    if (r.isEmpty()) throw new IllegalArgumentException("用户角色无效或已停用");
    return r.get(0);
  }

  public String nameOfUser(long userId) {
    List<String> r = db.queryForList("SELECT r.name FROM sys_user u JOIN sys_role r ON r.code=COALESCE(NULLIF(u.role_code,''),u.role) WHERE u.id=?", String.class, userId);
    return r.isEmpty() ? "" : r.get(0);
  }

  public List<Map<String, Object>> list() {
    return db.queryForList("SELECT r.id,r.code,r.name,r.base_role baseRole,r.builtin,r.status,r.remark,r.created_at createdAt,(SELECT COUNT(*) FROM sys_user u WHERE COALESCE(NULLIF(u.role_code,''),u.role)=r.code) userCount,(SELECT COUNT(*) FROM role_permission p WHERE p.role=r.code) permissionCount FROM sys_role r ORDER BY r.builtin DESC,r.id");
  }

  /** 创建、编辑用户时可选的角色：管理员看到全部启用的角色，经理只能分配“业务员层级”的角色。 */
  public List<Map<String, Object>> options(SessionUser actor) {
    if ("ADMIN".equals(actor.role())) return db.queryForList("SELECT code,name,base_role baseRole FROM sys_role WHERE status=1 ORDER BY builtin DESC,id");
    return db.queryForList("SELECT code,name,base_role baseRole FROM sys_role WHERE status=1 AND base_role='OPERATOR' ORDER BY builtin DESC,id");
  }

  private void admin(SessionUser a) { if (!"ADMIN".equals(a.role())) throw new AccessDeniedException("仅管理员可以管理角色"); }

  @Transactional
  public Map<String, Object> create(SessionUser actor, Map<String, Object> b) {
    admin(actor);
    String name = str(b.get("name")), code = str(b.get("code")).toUpperCase(Locale.ROOT), base = str(b.get("baseRole")), remark = str(b.get("remark"));
    if (name.length() < 2 || name.length() > 30) throw new IllegalArgumentException("角色名称为 2 到 30 个字");
    if (!BASES.contains(base)) throw new IllegalArgumentException("请选择权限模板");
    if (code.isEmpty()) code = "ROLE_" + (System.currentTimeMillis() % 100000000L);
    if (!code.matches("^[A-Z][A-Z0-9_]{1,29}$")) throw new IllegalArgumentException("角色编码为 2 到 30 位大写字母、数字或下划线，且以字母开头");
    if (remark.length() > 200) throw new IllegalArgumentException("备注最多 200 字");
    try { db.update("INSERT INTO sys_role(code,name,base_role,builtin,status,remark) VALUES(?,?,?,0,1,?)", code, name, base, remark.isEmpty() ? null : remark); }
    catch (DuplicateKeyException e) { throw new IllegalArgumentException("角色编码已存在"); }
    // 按模板复制权限；管理员模板的权限来自权限表本身，无需复制
    db.update("INSERT IGNORE INTO role_permission(role,permission_code) SELECT ?,permission_code FROM role_permission WHERE role=?", code, base);
    long id = db.queryForObject("SELECT id FROM sys_role WHERE code=?", Long.class, code);
    audit.log(actor.id(), "CREATE", "ROLE", id, "管理员新增了角色「" + name + "」（编码 " + code + "），权限模板为" + baseLabel(base));
    return Map.of("ok", true, "id", id, "code", code);
  }

  @Transactional
  public Map<String, Object> update(SessionUser actor, long id, Map<String, Object> b) {
    admin(actor);
    Map<String, Object> old = db.queryForMap("SELECT code,name,builtin,status FROM sys_role WHERE id=?", id);
    String name = b.containsKey("name") ? str(b.get("name")) : String.valueOf(old.get("name"));
    String remark = b.containsKey("remark") ? str(b.get("remark")) : "";
    int status = b.containsKey("status") ? Integer.parseInt(String.valueOf(b.get("status"))) : ((Number) old.get("status")).intValue();
    if (name.length() < 2 || name.length() > 30) throw new IllegalArgumentException("角色名称为 2 到 30 个字");
    if (remark.length() > 200) throw new IllegalArgumentException("备注最多 200 字");
    if (status != 0 && status != 1) throw new IllegalArgumentException("状态值无效");
    if (status == 0 && ((Number) old.get("builtin")).intValue() == 1) throw new IllegalArgumentException("内置角色不能停用");
    db.update("UPDATE sys_role SET name=?,remark=?,status=? WHERE id=?", name, remark.isEmpty() ? null : remark, status, id);
    audit.log(actor.id(), "UPDATE", "ROLE", id, "管理员修改了角色「" + old.get("name") + "」：名称 → " + name + "，状态 → " + (status == 1 ? "启用" : "停用"));
    return Map.of("ok", true);
  }

  @Transactional
  public Map<String, Object> delete(SessionUser actor, long id) {
    admin(actor);
    Map<String, Object> r = db.queryForMap("SELECT code,name,builtin FROM sys_role WHERE id=?", id);
    if (((Number) r.get("builtin")).intValue() == 1) throw new IllegalArgumentException("内置角色不能删除");
    Integer n = db.queryForObject("SELECT COUNT(*) FROM sys_user WHERE role_code=?", Integer.class, r.get("code"));
    if (n != null && n > 0) throw new IllegalArgumentException("还有 " + n + " 个用户使用该角色，请先改为其他角色");
    db.update("DELETE FROM role_permission WHERE role=?", r.get("code"));
    db.update("DELETE FROM sys_role WHERE id=?", id);
    audit.log(actor.id(), "DELETE", "ROLE", id, "管理员删除了角色「" + r.get("name") + "」");
    return Map.of("ok", true);
  }

  private static String str(Object o) { return o == null ? "" : String.valueOf(o).trim(); }
  private static String baseLabel(String b) { return "ADMIN".equals(b) ? "系统管理员" : "MANAGER".equals(b) ? "运营经理" : "业务专员"; }
}
