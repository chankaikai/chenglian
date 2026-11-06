package com.scm.service;

import com.scm.security.SessionUser;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

/** Resolves effective permissions on each request so administrator changes take effect immediately. */
@Service("permissionService")
public class PermissionService {
  private final JdbcTemplate db;
  public PermissionService(JdbcTemplate db) { this.db = db; }

  // 权限每个请求都要查，这里做 3 秒的内存缓存；管理员改权限时会立即清空缓存。
  private final java.util.concurrent.ConcurrentHashMap<Long, Object[]> cache = new java.util.concurrent.ConcurrentHashMap<>();
  private volatile Object[] adminCache;
  public void invalidate() { cache.clear(); adminCache = null; scopeCache.clear(); }
  @SuppressWarnings("unchecked")
  private Set<String> adminSet() {
    Object[] e = adminCache; long now = System.currentTimeMillis();
    if (e != null && now - (Long) e[0] < 10000) return (Set<String>) e[1];
    Set<String> v = new LinkedHashSet<>(db.queryForList("SELECT permission_code FROM permission ORDER BY permission_code", String.class));
    adminCache = new Object[] { now, v };
    return v;
  }

  public boolean has(Authentication authentication, String permission) {
    if (authentication == null || !(authentication.getPrincipal() instanceof SessionUser user)) return false;
    return has(user, permission);
  }
  public boolean has(SessionUser user, String permission) {
    if ("ADMIN".equals(user.role())) return adminSet().contains(permission);
    return permissions(user.id(), user.role()).contains(permission) && scopeAllows(user.id(), permission);
  }

  // ---------- 业务范围：按所在部门的业务类型限制可用业务 ----------
  private final java.util.concurrent.ConcurrentHashMap<Long, Object[]> scopeCache = new java.util.concurrent.ConcurrentHashMap<>();
  /** 用户所属（成员或负责人）的启用部门的业务类型集合；管理员返回全部。 */
  @SuppressWarnings("unchecked")
  public Set<String> scopes(long userId, String role) {
    if ("ADMIN".equals(role)) return new LinkedHashSet<>(List.of("PURCHASE", "SALES", "WAREHOUSE", "GENERAL"));
    Object[] e = scopeCache.get(userId); long now = System.currentTimeMillis();
    if (e != null && now - (Long) e[0] < 3000) return new LinkedHashSet<>((Set<String>) e[1]);
    Set<String> v = new LinkedHashSet<>(db.queryForList("SELECT DISTINCT d.biz_type FROM department d WHERE d.status=1 AND (d.manager_id=? OR EXISTS (SELECT 1 FROM user_department ud WHERE ud.dept_id=d.id AND ud.user_id=?))", String.class, userId, userId));
    if (scopeCache.size() > 5000) scopeCache.clear();
    scopeCache.put(userId, new Object[] { now, v });
    return new LinkedHashSet<>(v);
  }
  /** 权限点需要的业务类型；null 表示不受业务范围限制。 */
  static Set<String> requiredScopes(String code) {
    int i = code.indexOf(':'); if (i < 0) return null;
    String m = code.substring(0, i), a = code.substring(i + 1);
    switch (m) {
      case "purchase":
        if (a.equals("inbound")) return Set.of("WAREHOUSE");
        if (a.equals("return")) return Set.of("PURCHASE", "WAREHOUSE");
        return Set.of("PURCHASE");
      case "sale": return a.equals("outbound") ? Set.of("WAREHOUSE") : Set.of("SALES");
      case "inventory": return a.equals("view") || a.equals("movement") || a.equals("warning") || a.equals("export") ? Set.of("PURCHASE", "SALES", "WAREHOUSE") : Set.of("WAREHOUSE");
      case "warehouse": return a.equals("view") ? Set.of("PURCHASE", "SALES", "WAREHOUSE") : Set.of("WAREHOUSE");
      case "product": return a.equals("view") || a.equals("history") ? Set.of("PURCHASE", "SALES", "WAREHOUSE") : Set.of("PURCHASE", "WAREHOUSE");
      case "partner": return Set.of("PURCHASE", "SALES");
      default: return null;
    }
  }
  private boolean scopeAllows(long userId, String permission) {
    Set<String> need = requiredScopes(permission);
    if (need == null) return true;
    Set<String> mine = scopes(userId, "OPERATOR");
    for (String n : need) if (mine.contains(n)) return true;
    return false;
  }
  /** 生效权限：角色权限 ∩ 部门业务范围。登录和 /me 用它，前端菜单因此随部门自动变化。 */
  public Set<String> effectivePermissions(long userId, String role) {
    Set<String> raw = permissions(userId, role);
    if ("ADMIN".equals(role)) return raw;
    Set<String> out = new LinkedHashSet<>();
    for (String c : raw) if (scopeAllows(userId, c)) out.add(c);
    return out;
  }
  @SuppressWarnings("unchecked")
  public Set<String> permissions(long userId, String role) {
    if ("ADMIN".equals(role)) return new LinkedHashSet<>(adminSet());
    Object[] e = cache.get(userId); long now = System.currentTimeMillis();
    if (e != null && now - (Long) e[0] < 3000 && role.equals(e[1])) return new LinkedHashSet<>((Set<String>) e[2]);
    Set<String> v = loadPermissions(userId, role);
    if (cache.size() > 5000) cache.clear();
    cache.put(userId, new Object[] { now, role, v });
    return new LinkedHashSet<>(v);
  }
  private Set<String> loadPermissions(long userId, String role) {
    Integer override = db.queryForObject("SELECT COALESCE((SELECT override_enabled FROM user_permission_config WHERE user_id=?),0)", Integer.class, userId);
    String sql = override != null && override == 1
        ? "SELECT permission_code FROM user_permission WHERE user_id=? ORDER BY permission_code"
        : "SELECT permission_code FROM role_permission WHERE role=? ORDER BY permission_code";
    List<String> values = override != null && override == 1
        ? db.queryForList(sql, String.class, userId)
        : db.queryForList(sql, String.class, effectiveRoleCode(userId, role));
    return new LinkedHashSet<>(values);
  }
  /** 具体角色编码：用户表 role_code 有值时用它，没有则用层级角色。 */
  private String effectiveRoleCode(long userId, String role) {
    List<String> r = db.queryForList("SELECT NULLIF(role_code,'') FROM sys_user WHERE id=?", String.class, userId);
    return r.isEmpty() || r.get(0) == null ? role : r.get(0);
  }
  public List<Map<String,Object>> catalog() {
    return db.queryForList("SELECT permission_code code,module_name module,permission_name name FROM permission ORDER BY FIELD(module_name,'系统与用户','基础资料','采购','销售','审批','库存','通知与报表','工作台'),permission_code");
  }
  public Map<String,Object> userConfig(long userId) {
    String role = db.queryForObject("SELECT role FROM sys_user WHERE id=?", String.class, userId);
    Integer override = db.queryForObject("SELECT COALESCE((SELECT override_enabled FROM user_permission_config WHERE user_id=?),0)", Integer.class, userId);
    return Map.of("userId",userId,"role",role,"overrideEnabled",override!=null&&override==1,
        "permissions",new ArrayList<>(permissions(userId,role)),"rolePermissions",rolePermissions(role));
  }
  public List<String> rolePermissions(String role) {
    return db.queryForList("SELECT permission_code FROM role_permission WHERE role=? ORDER BY permission_code", String.class, role);
  }
  public void replaceUserPermissions(long userId, Collection<String> permissions) {
    validate(permissions);
    invalidate();
    db.update("INSERT INTO user_permission_config(user_id,override_enabled) VALUES(?,1) ON DUPLICATE KEY UPDATE override_enabled=1",userId);
    db.update("DELETE FROM user_permission WHERE user_id=?",userId);
    for (String permission : permissions) db.update("INSERT INTO user_permission(user_id,permission_code) VALUES(?,?)",userId,permission);
  }
  public void resetUserPermissions(long userId) {
    invalidate();
    db.update("DELETE FROM user_permission WHERE user_id=?",userId);
    db.update("INSERT INTO user_permission_config(user_id,override_enabled) VALUES(?,0) ON DUPLICATE KEY UPDATE override_enabled=0",userId);
  }
  public void replaceRolePermissions(String role, Collection<String> permissions) {
    Integer known = db.queryForObject("SELECT COUNT(*) FROM sys_role WHERE code=?", Integer.class, role);
    if (known == null || known == 0) throw new IllegalArgumentException("用户角色无效");
    validate(permissions);
    invalidate();
    db.update("DELETE FROM role_permission WHERE role=?",role);
    for (String permission : permissions) db.update("INSERT INTO role_permission(role,permission_code) VALUES(?,?)",role,permission);
  }
  private void validate(Collection<String> permissions) {
    if (permissions == null) throw new IllegalArgumentException("权限列表不能为空");
    Set<String> known = new HashSet<>(db.queryForList("SELECT permission_code FROM permission",String.class));
    if (!known.containsAll(permissions)) throw new IllegalArgumentException("包含未知权限点");
  }
}
