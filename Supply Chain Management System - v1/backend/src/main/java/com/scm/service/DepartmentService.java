package com.scm.service;

import com.scm.security.SessionUser;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 部门最多三级（一级部门、二级部门、三级小组）。
 * 管理范围：管理员全部；经理只管 manager_id 等于自己的部门，且只能在这些部门下面新建下一级。
 * 人员与部门是多对多（user_department）。入群、退群通过 {@link MembershipEvent} 通知群组空间，与成员变更同一事务。
 */
@Service
public class DepartmentService {
  public static final int MAX_LEVEL = 3;
  /** 业务类型：决定部门成员能看到、能做哪些业务。 */
  public static final Set<String> BIZ_TYPES = Set.of("PURCHASE", "SALES", "WAREHOUSE", "GENERAL");
  public static String bizLabel(String t) { return switch (t) { case "PURCHASE" -> "采购部"; case "SALES" -> "销售部"; case "WAREHOUSE" -> "仓储部"; default -> "综合/行政"; }; }
  /** type：JOIN / LEAVE。 */
  public record MembershipEvent(String type, long userId, long deptId) {}

  private final JdbcTemplate db;
  private final PermissionService permissions;
  private final AuditLogger audit;
  private final ApplicationEventPublisher events;

  public DepartmentService(JdbcTemplate db, PermissionService permissions, AuditLogger audit, ApplicationEventPublisher events) {
    this.db = db; this.permissions = permissions; this.audit = audit; this.events = events;
  }

  // ---------- 范围判断 ----------
  private boolean isAdmin(SessionUser a) { return "ADMIN".equals(a.role()); }
  private void must(SessionUser a, String code) { if (!permissions.has(a, code)) throw new AccessDeniedException("缺少权限：" + code); }

  private Map<String, Object> dept(long id) {
    List<Map<String, Object>> r = db.queryForList("SELECT id,code,name,parent_id,manager_id,sort_no,remark,status,biz_type FROM department WHERE id=?", id);
    if (r.isEmpty()) throw new IllegalArgumentException("部门不存在");
    return r.get(0);
  }
  private static long num(Object o) { return ((Number) o).longValue(); }
  private static boolean sameId(Object a, long b) { return a != null && num(a) == b; }

  public int level(long id) {
    int level = 1; Long cur = parentOf(id);
    while (cur != null && level < 10) { level++; cur = parentOf(cur); }
    return level;
  }
  private Long parentOf(long id) { List<Long> r = db.queryForList("SELECT parent_id FROM department WHERE id=?", Long.class, id); return r.isEmpty() ? null : r.get(0); }

  /** 当前用户能“管理”的部门：管理员全部，经理为自己负责的部门。 */
  public boolean canManage(SessionUser a, long deptId) {
    if (isAdmin(a)) return true;
    if (!"MANAGER".equals(a.role())) return false;
    return sameId(dept(deptId).get("manager_id"), a.id());
  }
  /** 当前用户能“查看”的部门：管理员全部，经理为自己负责的部门及其全部下级。 */
  public Set<Long> visibleIds(SessionUser a) {
    Set<Long> out = new HashSet<>();
    if (isAdmin(a)) { out.addAll(db.queryForList("SELECT id FROM department", Long.class)); return out; }
    if ("MANAGER".equals(a.role())) out.addAll(db.queryForList("WITH RECURSIVE t AS (SELECT id FROM department WHERE manager_id=? UNION ALL SELECT c.id FROM department c JOIN t ON c.parent_id=t.id) SELECT id FROM t", Long.class, a.id()));
    return out;
  }
  /** 某部门及其全部下级。 */
  public List<Long> subtree(long deptId) {
    return db.queryForList("WITH RECURSIVE t AS (SELECT id FROM department WHERE id=? UNION ALL SELECT c.id FROM department c JOIN t ON c.parent_id=t.id) SELECT id FROM t", Long.class, deptId);
  }
  private void mustSee(SessionUser a, long deptId) { if (!visibleIds(a).contains(deptId)) throw new AccessDeniedException("无权查看该部门"); }
  private void mustManage(SessionUser a, long deptId) { if (!canManage(a, deptId)) throw new AccessDeniedException("无权管理该部门：只有管理员和该部门的负责人可以操作"); }

  // ---------- 部门树 ----------
  public List<Map<String, Object>> list(SessionUser actor, String keyword, String status) {
    Set<Long> visible = visibleIds(actor);
    StringBuilder sql = new StringBuilder("SELECT d.id,d.code,d.name,d.parent_id,d.manager_id,d.sort_no,d.remark,d.status,d.biz_type,d.created_at,"
        + "(SELECT p.name FROM department p WHERE p.id=d.parent_id) parent_name,"
        + "(SELECT COALESCE(m.real_name,m.username) FROM sys_user m WHERE m.id=d.manager_id) manager_name,"
        + "(SELECT COUNT(*) FROM user_department ud WHERE ud.dept_id=d.id) member_count,"
        + "(SELECT COUNT(*) FROM department c WHERE c.parent_id=d.id) child_count FROM department d WHERE 1=1");
    List<Object> args = new ArrayList<>();
    if (keyword != null && !keyword.isBlank()) { sql.append(" AND (d.code LIKE ? OR d.name LIKE ?)"); String k = "%" + keyword.trim() + "%"; args.add(k); args.add(k); }
    if (status != null && !status.isBlank()) { sql.append(" AND d.status=?"); args.add(Integer.parseInt(status)); }
    sql.append(" ORDER BY d.sort_no,d.id");
    List<Map<String, Object>> rows = new ArrayList<>();
    for (Map<String, Object> r : db.queryForList(sql.toString(), args.toArray())) {
      long id = num(r.get("id"));
      if (!visible.contains(id)) continue;
      r.put("level", level(id));
      r.put("can_manage", canManage(actor, id));
      r.put("can_create_child", canManage(actor, id) && num(r.get("level")) < MAX_LEVEL);
      rows.add(r);
    }
    return rows;
  }

  /** 下拉选择用：任何已登录用户可读，只含启用的部门。 */
  public List<Map<String, Object>> options() { return db.queryForList("SELECT id,name,parent_id,biz_type FROM department WHERE status=1 ORDER BY sort_no,id"); }

  /** 可选负责人：启用的经理；仅当系统里启用的经理不超过一名时，管理员可暂代。 */
  public List<Map<String, Object>> leaderCandidates(SessionUser actor) {
    List<Map<String, Object>> managers = db.queryForList("SELECT id,username,COALESCE(real_name,username) name,role FROM sys_user WHERE status=1 AND role='MANAGER' ORDER BY id");
    if (isAdmin(actor) && managers.size() <= 1) managers.addAll(db.queryForList("SELECT id,username,COALESCE(real_name,username) name,role FROM sys_user WHERE status=1 AND role='ADMIN' ORDER BY id"));
    return managers;
  }
  private void assertLeader(SessionUser actor, long leaderId) {
    for (Map<String, Object> c : leaderCandidates(actor)) if (num(c.get("id")) == leaderId) return;
    throw new IllegalArgumentException("负责人必须是启用的经理；只有系统里仅有一名经理时，管理员才可以暂代");
  }

  /** 登录页部门列表：启用的一级部门（不含默认部门），只给名称和业务类型。 */
  public List<Map<String, Object>> loginOptions() { return db.queryForList("SELECT id,name,biz_type FROM department WHERE status=1 AND parent_id IS NULL AND code<>'DEFAULT' ORDER BY sort_no,id"); }

  public static final String DEFAULT_CODE = "DEFAULT";
  public long defaultDeptId() { return db.queryForObject("SELECT id FROM department WHERE code=?", Long.class, DEFAULT_CODE); }
  private boolean isDefault(Map<String, Object> d) { return DEFAULT_CODE.equals(d.get("code")); }

  /** 新建用户时可以选择的部门：管理员为全部启用中的部门，经理为自己负责的部门。 */
  public List<Map<String, Object>> assignable(SessionUser actor) {
    if (isAdmin(actor)) return db.queryForList("SELECT id,name,code,parent_id FROM department WHERE status=1 ORDER BY sort_no,id");
    return db.queryForList("SELECT id,name,code,parent_id FROM department WHERE status=1 AND manager_id=? ORDER BY sort_no,id", actor.id());
  }

  /** 新用户入部门：不选时管理员创建的用户进入默认部门，经理必须选自己负责的部门。与创建用户在同一事务内。 */
  @Transactional
  public void assignOnCreate(SessionUser actor, long userId, Object raw) {
    List<Long> ids = new ArrayList<>();
    if (raw instanceof Collection<?> c) for (Object o : c) { if (o != null && !String.valueOf(o).isBlank()) ids.add(Long.valueOf(String.valueOf(o))); }
    if (ids.isEmpty()) {
      if (!isAdmin(actor)) throw new IllegalArgumentException("请选择新用户所属的部门（只能选择自己负责的部门）");
      ids.add(defaultDeptId());
    }
    for (Long deptId : new LinkedHashSet<>(ids)) {
      Map<String, Object> d = dept(deptId);
      if (num(d.get("status")) != 1) throw new IllegalArgumentException("部门「" + d.get("name") + "」已停用，不能加入新用户");
      if (!isAdmin(actor) && !canManage(actor, deptId)) throw new AccessDeniedException("只能把新用户放进自己负责的部门");
      db.update("INSERT IGNORE INTO user_department(user_id,dept_id) VALUES(?,?)", userId, deptId);
      events.publishEvent(new MembershipEvent("JOIN", userId, deptId));
      audit.log(actor.id(), "MEMBER_ADD", "department", deptId, actorLabel(actor) + "创建用户时将" + personLabel(userId) + "加入「" + path(deptId) + "」");
    }
  }

  public Map<String, Object> save(SessionUser actor, Long id, Map<String, Object> body) {
    must(actor, id == null ? "department:create" : "department:edit");
    String code = text(body.get("code")), name = text(body.get("name")), remark = text(body.get("remark"));
    if (code.isEmpty() || name.isEmpty()) throw new IllegalArgumentException("部门编码和名称不能为空");
    if (code.length() > 30 || name.length() > 60 || remark.length() > 200) throw new IllegalArgumentException("编码最长 30 字、名称最长 60 字、备注最长 200 字");
    int sort = body.get("sortNo") == null || String.valueOf(body.get("sortNo")).isBlank() ? 0 : Integer.parseInt(String.valueOf(body.get("sortNo")));
    int status = body.get("status") == null ? 1 : Integer.parseInt(String.valueOf(body.get("status")));
    if (status != 0 && status != 1) throw new IllegalArgumentException("状态值无效");
    String bizType = text(body.get("bizType")).toUpperCase();
    if (!bizType.isEmpty() && !BIZ_TYPES.contains(bizType)) throw new IllegalArgumentException("业务类型无效");
    Object leaderRaw = body.get("managerId");
    if (leaderRaw == null || String.valueOf(leaderRaw).isBlank()) throw new IllegalArgumentException("每个部门必须指定一名负责人");
    long leader = Long.parseLong(String.valueOf(leaderRaw));
    if (id == null || !sameId(dept(id).get("manager_id"), leader)) assertLeader(actor, leader);
    try {
      if (id == null) {
        Long parent = body.get("parentId") == null || String.valueOf(body.get("parentId")).isBlank() ? null : Long.valueOf(String.valueOf(body.get("parentId")));
        if (parent == null) { if (!isAdmin(actor)) throw new AccessDeniedException("经理不能创建一级部门，只能在自己负责的部门下创建下一级"); }
        else {
          dept(parent);
          if (level(parent) >= MAX_LEVEL) throw new IllegalArgumentException("部门最多三级，三级小组下面不能再创建");
          mustManage(actor, parent);
        }
        // 下级部门继承上级的业务类型；一级部门未填写则为综合/行政
        String biz = parent != null ? String.valueOf(dept(parent).get("biz_type")) : (bizType.isEmpty() ? "GENERAL" : bizType);
        db.update("INSERT INTO department(code,name,parent_id,manager_id,sort_no,remark,status,biz_type) VALUES(?,?,?,?,?,?,?,?)", code, name, parent, leader, sort, remark.isEmpty() ? null : remark, status, biz);
        permissions.invalidate();
        long target = Objects.requireNonNull(db.queryForObject("SELECT LAST_INSERT_ID()", Long.class));
        audit.log(actor.id(), "CREATE", "department", target, actorLabel(actor) + "新增了" + levelName(parent == null ? 1 : level(parent) + 1) + "「" + name + "」（编码 " + code + "），上级为「" + (parent == null ? "无" : String.valueOf(dept(parent).get("name"))) + "」，负责人 " + userName(leader));
        return Map.of("ok", true, "id", target);
      }
      Map<String, Object> old = dept(id);
      mustManage(actor, id);
      if (isDefault(old) && (status != 1 || !DEFAULT_CODE.equals(code))) throw new IllegalArgumentException("默认部门不能停用，编码也不能修改");
      if (!sameId(old.get("manager_id"), leader) && old.get("manager_id") != null) {
        // 负责人变更：必须是已选好的接任人（assertLeader 已校验），旧负责人不会留下空缺
        audit.log(actor.id(), "LEADER_CHANGE", "department", id, actorLabel(actor) + "将部门「" + old.get("name") + "」的负责人由 " + userName(num(old.get("manager_id"))) + " 更换为 " + userName(leader));
      }
      db.update("UPDATE department SET code=?,name=?,manager_id=?,sort_no=?,remark=?,status=? WHERE id=?", code, name, leader, sort, remark.isEmpty() ? null : remark, status, id);
      if (!bizType.isEmpty() && old.get("parent_id") == null && !isDefault(old) && !bizType.equals(String.valueOf(old.get("biz_type")))) {
        // 只有一级部门能改业务类型，改后整棵子树同步，保证下级与上级一致
        for (Long d : subtree(id)) db.update("UPDATE department SET biz_type=? WHERE id=?", bizType, d);
        audit.log(actor.id(), "UPDATE", "department", id, actorLabel(actor) + "将部门「" + old.get("name") + "」的业务类型由 " + bizLabel(String.valueOf(old.get("biz_type"))) + " 改为 " + bizLabel(bizType));
      }
      permissions.invalidate();
      audit.log(actor.id(), "UPDATE", "department", id, actorLabel(actor) + "修改了" + levelName(level(id)) + "「" + old.get("name") + "」（编码 " + old.get("code") + "）：名称 " + old.get("name") + " → " + name + "；编码 " + old.get("code") + " → " + code + "；状态 " + (num(old.get("status")) == 1 ? "启用" : "停用") + " → " + (status == 1 ? "启用" : "停用") + "；排序 " + old.get("sort_no") + " → " + sort);
      return Map.of("ok", true, "id", id);
    } catch (DuplicateKeyException e) { throw new IllegalArgumentException("部门编码已存在"); }
  }

  @Transactional
  public Map<String, Object> delete(SessionUser actor, long id) {
    must(actor, "department:delete");
    Map<String, Object> d = dept(id);
    mustManage(actor, id);
    if (subtree(id).contains(defaultDeptId())) throw new IllegalArgumentException("默认部门不能删除");
    List<Long> tree = subtree(id);
    String in = String.join(",", java.util.Collections.nCopies(tree.size(), "?"));
    Long members = db.queryForObject("SELECT COUNT(*) FROM user_department WHERE dept_id IN (" + in + ")", Long.class, tree.toArray());
    if (members != null && members > 0) throw new IllegalArgumentException("该部门及其下级部门仍有 " + members + " 名人员，请先移出或调动后再删除");
    // 本系统的采购、销售单据没有关联部门，因此不存在“未完成单据”的部门归属；若今后单据增加部门字段，需在此补充校验。
    for (Long t : tree) events.publishEvent(new MembershipEvent("DELETE", 0, t));
    db.update("DELETE FROM department WHERE id IN (" + in + ")", tree.toArray());
    audit.log(actor.id(), "DELETE", "department", id, actorLabel(actor) + "删除了" + levelName(level0(d)) + "「" + d.get("name") + "」（编码 " + d.get("code") + "）及其 " + (tree.size() - 1) + " 个下级部门");
    return Map.of("deleted", true);
  }
  private int level0(Map<String, Object> d) { return d.get("parent_id") == null ? 1 : Math.min(MAX_LEVEL, level(num(d.get("id")))); }

  // ---------- 人员 ----------
  public Map<String, Object> members(SessionUser actor, long deptId, boolean includeChildren, int page, int size, String keyword) {
    must(actor, "department:view");
    dept(deptId); mustSee(actor, deptId);
    List<Long> ids = includeChildren ? subtree(deptId) : List.of(deptId);
    String in = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
    List<Object> args = new ArrayList<>(ids);
    StringBuilder where = new StringBuilder(" WHERE ud.dept_id IN (" + in + ")");
    if (keyword != null && !keyword.isBlank()) { where.append(" AND (u.real_name LIKE ? OR u.username LIKE ? OR u.employee_no LIKE ?)"); String k = "%" + keyword.trim() + "%"; args.add(k); args.add(k); args.add(k); }
    int safeSize = Math.min(Math.max(size, 1), 100), safePage = Math.max(page, 1);
    Long total = db.queryForObject("SELECT COUNT(*) FROM user_department ud JOIN sys_user u ON u.id=ud.user_id" + where, Long.class, args.toArray());
    List<Object> pageArgs = new ArrayList<>(args); pageArgs.add(safeSize); pageArgs.add((long) (safePage - 1) * safeSize);
    List<Map<String, Object>> items = db.queryForList("SELECT u.id user_id,u.username,u.real_name,u.employee_no,u.job_title,u.phone,u.role,u.status,d.id dept_id,d.name dept_name,ud.joined_at,"
        + "(d.manager_id=u.id) is_leader FROM user_department ud JOIN sys_user u ON u.id=ud.user_id JOIN department d ON d.id=ud.dept_id" + where + " ORDER BY d.sort_no,d.id,u.id LIMIT ? OFFSET ?", pageArgs.toArray());
    for (Map<String, Object> r : items) { r.put("phone", AuditLogger.maskPhone((String) r.get("phone"))); r.put("can_manage", canManage(actor, num(r.get("dept_id")))); }
    Map<String, Object> out = new LinkedHashMap<>(); out.put("items", items); out.put("total", total == null ? 0 : total); out.put("page", safePage); out.put("size", safeSize);
    return out;
  }

  /** 可加入部门的账号：启用、且尚未在该部门。只用于“从已有账号中选择”。 */
  public List<Map<String, Object>> addableUsers(SessionUser actor, long deptId, String keyword) {
    must(actor, "department:member_add"); mustManage(actor, deptId);
    String k = keyword == null ? "%" : "%" + keyword.trim() + "%";
    return db.queryForList("SELECT u.id,u.username,COALESCE(u.real_name,u.username) name,u.employee_no,u.role FROM sys_user u WHERE u.status=1 AND (u.username LIKE ? OR u.real_name LIKE ? OR u.employee_no LIKE ?) "
        + "AND NOT EXISTS (SELECT 1 FROM user_department ud WHERE ud.user_id=u.id AND ud.dept_id=?) ORDER BY u.id LIMIT 50", k, k, k, deptId);
  }

  @Transactional
  public Map<String, Object> addMember(SessionUser actor, long deptId, long userId) {
    must(actor, "department:member_add");
    Map<String, Object> d = dept(deptId); mustManage(actor, deptId);
    if (num(d.get("status")) != 1) throw new IllegalArgumentException("部门已停用，不能新增人员");
    activeUser(userId);
    if (db.update("INSERT IGNORE INTO user_department(user_id,dept_id) VALUES(?,?)", userId, deptId) == 0) throw new IllegalArgumentException("该人员已经在此部门");
    events.publishEvent(new MembershipEvent("JOIN", userId, deptId));
    audit.log(actor.id(), "MEMBER_ADD", "department", deptId, actorLabel(actor) + "将" + personLabel(userId) + "加入「" + path(deptId) + "」");
    return Map.of("ok", true);
  }

  /** 只改姓名、职位、手机号。 */
  @Transactional
  public Map<String, Object> editMember(SessionUser actor, long userId, Map<String, Object> body) {
    must(actor, "department:member_edit");
    if (!isAdmin(actor)) {
      boolean ok = false;
      for (Long dId : db.queryForList("SELECT dept_id FROM user_department WHERE user_id=?", Long.class, userId)) if (canManage(actor, dId)) { ok = true; break; }
      if (!ok) throw new AccessDeniedException("只能编辑自己负责部门内的人员");
    }
    Map<String, Object> old = db.queryForMap("SELECT real_name,job_title,phone FROM sys_user WHERE id=?", userId);
    String name = body.containsKey("realName") ? text(body.get("realName")) : String.valueOf(old.get("real_name") == null ? "" : old.get("real_name"));
    String title = body.containsKey("jobTitle") ? text(body.get("jobTitle")) : String.valueOf(old.get("job_title") == null ? "" : old.get("job_title"));
    String phone = body.containsKey("phone") ? text(body.get("phone")) : String.valueOf(old.get("phone") == null ? "" : old.get("phone"));
    if (name.isEmpty()) throw new IllegalArgumentException("姓名不能为空");
    if (title.length() > 50) throw new IllegalArgumentException("职位最长 50 个字符");
    if (!phone.isEmpty() && !phone.matches("^[0-9+\\-]{6,20}$")) throw new IllegalArgumentException("手机号格式不正确");
    db.update("UPDATE sys_user SET real_name=?,job_title=?,phone=? WHERE id=?", name, title.isEmpty() ? null : title, phone.isEmpty() ? null : phone, userId);
    audit.log(actor.id(), "MEMBER_EDIT", "department", userId, actorLabel(actor) + "编辑了人员" + personLabel(userId) + "：姓名 " + nz(old.get("real_name")) + " → " + name + "；职位 " + nz(old.get("job_title")) + " → " + title + "；手机号 " + AuditLogger.maskPhone((String) old.get("phone")) + " → " + AuditLogger.maskPhone(phone));
    return Map.of("ok", true);
  }

  @Transactional
  public Map<String, Object> removeMember(SessionUser actor, long deptId, long userId) {
    must(actor, "department:member_remove");
    Map<String, Object> d = dept(deptId); mustManage(actor, deptId);
    assertNotLeader(d, userId, "移出");
    if (db.update("DELETE FROM user_department WHERE user_id=? AND dept_id=?", userId, deptId) == 0) throw new IllegalArgumentException("该人员不在此部门");
    events.publishEvent(new MembershipEvent("LEAVE", userId, deptId));
    Integer left = db.queryForObject("SELECT COUNT(*) FROM user_department WHERE user_id=?", Integer.class, userId);
    if (left != null && left == 0) {
      // 不让任何人处于“没有部门”的状态：移出最后一个部门后自动归入默认部门
      long def = defaultDeptId();
      db.update("INSERT IGNORE INTO user_department(user_id,dept_id) VALUES(?,?)", userId, def);
      events.publishEvent(new MembershipEvent("JOIN", userId, def));
    }
    audit.log(actor.id(), "MEMBER_REMOVE", "department", deptId, actorLabel(actor) + "将" + personLabel(userId) + "从「" + path(deptId) + "」移出，并退出该部门群");
    return Map.of("ok", true);
  }

  /** 一次只调动一名人员；旧部门关系结束与新部门关系建立在同一事务内。 */
  @Transactional
  public Map<String, Object> moveMember(SessionUser actor, long userId, long fromDeptId, long toDeptId) {
    must(actor, "department:member_move");
    if (fromDeptId == toDeptId) throw new IllegalArgumentException("原部门和目标部门不能相同");
    Map<String, Object> from = dept(fromDeptId), to = dept(toDeptId);
    if (!canManage(actor, fromDeptId) || (!isAdmin(actor) && !canManage(actor, toDeptId))) throw new AccessDeniedException("经理必须同时有权管理原部门和新部门");
    if (num(to.get("status")) != 1) throw new IllegalArgumentException("目标部门已停用，不能调入");
    activeUser(userId);
    assertNotLeader(from, userId, "调走");
    Integer inFrom = db.queryForObject("SELECT COUNT(*) FROM user_department WHERE user_id=? AND dept_id=?", Integer.class, userId, fromDeptId);
    if (inFrom == null || inFrom == 0) throw new IllegalArgumentException("该人员不在原部门");
    Integer inTo = db.queryForObject("SELECT COUNT(*) FROM user_department WHERE user_id=? AND dept_id=?", Integer.class, userId, toDeptId);
    if (inTo != null && inTo > 0) throw new IllegalArgumentException("该人员已经在目标部门");
    db.update("DELETE FROM user_department WHERE user_id=? AND dept_id=?", userId, fromDeptId);
    db.update("INSERT INTO user_department(user_id,dept_id) VALUES(?,?)", userId, toDeptId);
    events.publishEvent(new MembershipEvent("LEAVE", userId, fromDeptId));
    events.publishEvent(new MembershipEvent("JOIN", userId, toDeptId));
    audit.log(actor.id(), "MEMBER_MOVE", "department", toDeptId, actorLabel(actor) + "将" + personLabel(userId) + "从「" + path(fromDeptId) + "」调动到「" + path(toDeptId) + "」");
    return Map.of("ok", true);
  }

  /** 批量调动：逐个处理，成功的立即生效，失败的返回原因，不会因为个别人失败而整体回滚。 */
  public Map<String, Object> moveMembers(SessionUser actor, List<Map<String, Object>> items, long toDeptId) {
    if (items == null || items.isEmpty()) throw new IllegalArgumentException("请先选择要调动的人员");
    if (items.size() > 200) throw new IllegalArgumentException("一次最多调动 200 人");
    int moved = 0; List<Map<String, Object>> failed = new ArrayList<>();
    for (Map<String, Object> it : items) {
      long uid = Long.parseLong(String.valueOf(it.get("userId"))), from = Long.parseLong(String.valueOf(it.get("fromDeptId")));
      try { moveMember(actor, uid, from, toDeptId); moved++; }
      catch (RuntimeException e) { failed.add(Map.of("userId", uid, "name", personLabel(uid), "reason", String.valueOf(e.getMessage()))); }
    }
    return Map.of("ok", true, "moved", moved, "failed", failed);
  }

  /** 当前负责人在移出、调走、停用、降级之前必须先把部门交给接任人。 */
  private void assertNotLeader(Map<String, Object> dept, long userId, String verb) {
    if (sameId(dept.get("manager_id"), userId)) throw new IllegalArgumentException("该人员是部门「" + dept.get("name") + "」的负责人，" + verb + "之前请先在部门编辑里指定接任负责人");
  }
  /** 供用户停用/改角色时调用：返回此人负责的部门名称，非空则必须先交接。 */
  public List<String> ledDepartments(long userId) { return db.queryForList("SELECT name FROM department WHERE manager_id=?", String.class, userId); }

  // ---------- 小工具 ----------
  private void activeUser(long userId) {
    Integer ok = db.queryForObject("SELECT COUNT(*) FROM sys_user WHERE id=? AND status=1", Integer.class, userId);
    if (ok == null || ok == 0) throw new IllegalArgumentException("账号不存在或已停用");
  }
  public String path(long deptId) {
    List<String> names = new ArrayList<>(); Long cur = deptId; int guard = 0;
    while (cur != null && guard++ < 10) { Map<String, Object> d = dept(cur); names.add(0, String.valueOf(d.get("name"))); cur = d.get("parent_id") == null ? null : num(d.get("parent_id")); }
    return String.join(" / ", names);
  }
  private String userName(long id) { List<String> r = db.queryForList("SELECT COALESCE(real_name,username) FROM sys_user WHERE id=?", String.class, id); return r.isEmpty() ? "未知用户" : r.get(0); }
  private String personLabel(long id) {
    List<Map<String, Object>> r = db.queryForList("SELECT role,COALESCE(real_name,username) n,employee_no FROM sys_user WHERE id=?", id);
    if (r.isEmpty()) return "未知用户";
    Object no = r.get(0).get("employee_no");
    return AuditLogger.roleLabel(r.get(0).get("role")) + r.get(0).get("n") + (no == null || String.valueOf(no).isBlank() ? "" : "（工号 " + no + "）");
  }
  private String actorLabel(SessionUser a) { return AuditLogger.roleLabel(a.role()) + (a.realName() == null || a.realName().isBlank() ? a.username() : a.realName()); }
  private static String levelName(int level) { return level == 1 ? "一级部门" : level == 2 ? "二级部门" : "三级小组"; }
  private static String nz(Object o) { return o == null || String.valueOf(o).isBlank() ? "（空）" : String.valueOf(o); }
  private static String text(Object v) { return v == null ? "" : String.valueOf(v).trim(); }
}
