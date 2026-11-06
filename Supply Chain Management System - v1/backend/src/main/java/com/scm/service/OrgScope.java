package com.scm.service;

import com.scm.security.SessionUser;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * 组织范围：以「一级部门」为一个业务单元，该一级部门下的所有下级部门和人员互相可见、互相审批。
 * 基础资料（商品、合作伙伴、仓库）带有所属部门；dept_id 为空表示公共资料，所有人可见。
 */
@Service
public class OrgScope {
  private final JdbcTemplate db;
  public OrgScope(JdbcTemplate db) { this.db = db; }

  private volatile Object[] treeCache;
  /** id → parent_id（启用与停用部门都算，保证历史资料仍能归属）。 */
  @SuppressWarnings("unchecked")
  private Map<Long, Long> parents() {
    Object[] e = treeCache; long now = System.currentTimeMillis();
    if (e != null && now - (Long) e[0] < 3000) return (Map<Long, Long>) e[1];
    Map<Long, Long> m = new HashMap<>();
    db.query("SELECT id,parent_id FROM department", rs -> { m.put(rs.getLong(1), rs.getObject(2) == null ? null : rs.getLong(2)); });
    treeCache = new Object[] { now, m };
    return m;
  }
  public void invalidate() { treeCache = null; }
  private long rootOf(long deptId, Map<Long, Long> p) {
    long cur = deptId; int guard = 0;
    while (p.get(cur) != null && guard++ < 10) cur = p.get(cur);
    return cur;
  }
  /** 用户所属部门（成员或负责人）直接对应的部门编号。 */
  public List<Long> userDepts(long userId) {
    return db.queryForList("SELECT DISTINCT x.id FROM (SELECT dept_id id FROM user_department WHERE user_id=? UNION SELECT id FROM department WHERE manager_id=? AND status=1) x ORDER BY x.id", Long.class, userId, userId);
  }
  /** 用户的首选部门：优先第一个直属成员部门。 */
  public Long primaryDept(long userId) {
    List<Long> r = db.queryForList("SELECT dept_id FROM user_department WHERE user_id=? ORDER BY dept_id LIMIT 1", Long.class, userId);
    if (!r.isEmpty()) return r.get(0);
    List<Long> d = userDepts(userId);
    return d.isEmpty() ? null : d.get(0);
  }
  /** 用户可见的部门集合：所属一级部门下的整棵树。 */
  public Set<Long> unitDepts(long userId) {
    Map<Long, Long> p = parents();
    Set<Long> roots = new HashSet<>();
    for (Long d : userDepts(userId)) if (p.containsKey(d)) roots.add(rootOf(d, p));
    Set<Long> out = new HashSet<>();
    for (Long id : p.keySet()) if (roots.contains(rootOf(id, p))) out.add(id);
    return out;
  }
  /** 给定部门及其全部下级。 */
  public Set<Long> subtreeOf(Collection<Long> deptIds) {
    Map<Long, Long> p = parents(); Set<Long> out = new HashSet<>();
    for (Long id : p.keySet()) { long cur = id; int g = 0; while (g++ < 10) { if (deptIds.contains(cur)) { out.add(id); break; } Long up = p.get(cur); if (up == null) break; cur = up; } }
    return out;
  }
  public boolean isAdmin(SessionUser u) { return "ADMIN".equals(u.role()); }
  /** 资料对该用户可见：管理员全部；公共资料全部；否则必须与用户同属一个一级部门。 */
  public boolean canSee(SessionUser u, Object deptId) {
    if (isAdmin(u) || deptId == null) return true;
    return unitDepts(u.id()).contains(((Number) deptId).longValue());
  }
  /** 拼 SQL 条件，返回形如 " AND (t.dept_id IS NULL OR t.dept_id IN (...))" 的片段；管理员返回空串。 */
  public String filterSql(SessionUser u, String column) {
    if (isAdmin(u)) return "";
    Set<Long> s = unitDepts(u.id());
    if (s.isEmpty()) return " AND " + column + " IS NULL";
    return " AND (" + column + " IS NULL OR " + column + " IN (" + String.join(",", s.stream().map(String::valueOf).toList()) + "))";
  }
  /** 仓库的可见范围更宽：除公共和本单元外，仓储部门的仓库对所有业务部门可见（采购要选收货仓库、销售要选发货仓库）。 */
  public String warehouseFilterSql(SessionUser u, String column) {
    if (isAdmin(u)) return "";
    Set<Long> s = unitDepts(u.id());
    String own = s.isEmpty() ? "" : " OR " + column + " IN (" + String.join(",", s.stream().map(String::valueOf).toList()) + ")";
    return " AND (" + column + " IS NULL" + own + " OR " + column + " IN (SELECT wd.id FROM department wd WHERE wd.biz_type='WAREHOUSE'))";
  }
  public boolean canSeeWarehouse(SessionUser u, Object deptId) {
    if (canSee(u, deptId)) return true;
    return db.queryForObject("SELECT COUNT(*) FROM department WHERE id=? AND biz_type='WAREHOUSE'", Integer.class, ((Number) deptId).longValue()) > 0;
  }
  /** 同一业务单元的所有启用用户编号（含自己）。 */
  public List<Long> unitUserIds(long userId) {
    Set<Long> s = unitDepts(userId);
    if (s.isEmpty()) return new ArrayList<>(List.of(userId));
    String in = String.join(",", s.stream().map(String::valueOf).toList());
    return new ArrayList<>(db.queryForList("SELECT DISTINCT u.id FROM sys_user u WHERE u.status=1 AND (EXISTS (SELECT 1 FROM user_department ud WHERE ud.user_id=u.id AND ud.dept_id IN (" + in + ")) OR EXISTS (SELECT 1 FROM department d WHERE d.manager_id=u.id AND d.id IN (" + in + ")))", Long.class));
  }
  public boolean sameUnit(long a, long b) {
    if (a == b) return true;
    Set<Long> x = unitDepts(a), y = unitDepts(b);
    for (Long d : x) if (y.contains(d)) return true;
    return false;
  }
  /** 申请人的审批人：同单元里除本人外的经理；没有则返回空，由管理员兜底。 */
  public List<Long> approvers(long requesterId) {
    List<Long> unit = unitUserIds(requesterId); unit.remove(Long.valueOf(requesterId));
    if (unit.isEmpty()) return List.of();
    String in = String.join(",", unit.stream().map(String::valueOf).toList());
    return db.queryForList("SELECT id FROM sys_user WHERE status=1 AND role='MANAGER' AND id IN (" + in + ")", Long.class);
  }
  public List<Long> admins() { return db.queryForList("SELECT id FROM sys_user WHERE status=1 AND role='ADMIN'", Long.class); }
  /** 提交申请后应通知的审批人：同单元经理，没有则所有管理员。 */
  public List<Long> notifyTargets(long requesterId) { List<Long> a = approvers(requesterId); return a.isEmpty() ? admins() : a; }
  /** actor 是否有权审批 requester 提交的内容。 */
  public boolean canApprove(SessionUser actor, long requesterId) {
    if (actor.id() == requesterId) return false;
    if (isAdmin(actor)) return true;
    return "MANAGER".equals(actor.role()) && sameUnit(actor.id(), requesterId);
  }
}
