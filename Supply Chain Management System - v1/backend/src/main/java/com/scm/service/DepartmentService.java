package com.scm.service;

import com.scm.security.ClientIp;
import com.scm.security.SessionUser;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 多级部门树。非管理员的新增、修改、删除均通过 MasterDataChangeService 走上一级审批。 */
@Service
public class DepartmentService {
  private final JdbcTemplate db;
  private final PermissionService permissions;
  private final MasterDataChangeService changes;

  public DepartmentService(JdbcTemplate db, PermissionService permissions, MasterDataChangeService changes) {
    this.db = db; this.permissions = permissions; this.changes = changes;
  }

  /** 部门列表（平铺，前端按 parent_id 组装成树）。 */
  public List<Map<String, Object>> list(String keyword, String status) {
    StringBuilder sql = new StringBuilder("SELECT d.id,d.code,d.name,d.parent_id,d.sort_no,d.remark,d.status,d.created_at,"
        + "(SELECT p.name FROM department p WHERE p.id=d.parent_id) parent_name,"
        + "(SELECT COUNT(*) FROM sys_user u WHERE u.dept_id=d.id) user_count FROM department d WHERE 1=1");
    List<Object> args = new ArrayList<>();
    if (keyword != null && !keyword.isBlank()) { sql.append(" AND (d.code LIKE ? OR d.name LIKE ?)"); String k = "%" + keyword.trim() + "%"; args.add(k); args.add(k); }
    if (status != null && !status.isBlank()) { sql.append(" AND d.status=?"); args.add(Integer.parseInt(status)); }
    sql.append(" ORDER BY d.sort_no,d.id");
    return db.queryForList(sql.toString(), args.toArray());
  }

  /** 下拉选择用，任何已登录用户可读，只含启用的部门。 */
  public List<Map<String, Object>> options() {
    return db.queryForList("SELECT id,name,parent_id FROM department WHERE status=1 ORDER BY sort_no,id");
  }

  @Transactional
  public Map<String, Object> save(SessionUser actor, Long id, Map<String, Object> body) {
    must(actor, id == null ? "department:create" : "department:edit");
    String code = text(body.get("code")), name = text(body.get("name"));
    if (code.isEmpty() || name.isEmpty()) throw new IllegalArgumentException("部门编码和名称不能为空");
    if (code.length() > 30 || name.length() > 60) throw new IllegalArgumentException("部门编码最长 30 个字符，名称最长 60 个字符");
    Long parent = longOrNull(body.get("parentId"));
    int sort = body.get("sortNo") == null || String.valueOf(body.get("sortNo")).isBlank() ? 0 : Integer.parseInt(String.valueOf(body.get("sortNo")));
    String remark = text(body.get("remark"));
    if (remark.length() > 200) throw new IllegalArgumentException("备注最长 200 个字符");
    int status = body.get("status") == null ? 1 : Integer.parseInt(String.valueOf(body.get("status")));
    if (status != 0 && status != 1) throw new IllegalArgumentException("状态值无效");
    changes.assertDepartmentParent(id, parent);
    Map<String, Object> after = new LinkedHashMap<>();
    after.put("code", code); after.put("name", name); after.put("parent_id", parent); after.put("sort_no", sort);
    after.put("remark", remark.isEmpty() ? null : remark); after.put("status", status);
    Map<String, Object> before = id == null ? null : snapshot(id);
    Map<String, Object> pending = changes.requestIfRequired(actor, "department", id == null ? "CREATE" : "UPDATE", id, before, after);
    if (pending != null) return pending;
    long target;
    try {
      if (id == null) {
        db.update("INSERT INTO department(code,name,parent_id,sort_no,remark,status) VALUES(?,?,?,?,?,?)", code, name, parent, sort, after.get("remark"), status);
        target = Objects.requireNonNull(db.queryForObject("SELECT LAST_INSERT_ID()", Long.class));
      } else {
        db.update("UPDATE department SET code=?,name=?,parent_id=?,sort_no=?,remark=?,status=? WHERE id=?", code, name, parent, sort, after.get("remark"), status, id);
        target = id;
      }
    } catch (DuplicateKeyException e) { throw new IllegalArgumentException("部门编码已存在"); }
    audit(actor, id == null ? "CREATE" : "UPDATE", target, code + " " + name);
    return Map.of("ok", true, "id", target);
  }

  @Transactional
  public Map<String, Object> delete(SessionUser actor, long id) {
    must(actor, "department:delete");
    Map<String, Object> before = snapshot(id);
    Long refs = db.queryForObject("SELECT (SELECT COUNT(*) FROM department WHERE parent_id=?)+(SELECT COUNT(*) FROM sys_user WHERE dept_id=?)", Long.class, id, id);
    if (refs != null && refs > 0) throw new IllegalArgumentException("该部门下仍有下级部门或员工，请先调整后再删除");
    Map<String, Object> pending = changes.requestIfRequired(actor, "department", "DELETE", id, before, Map.of());
    if (pending != null) return pending;
    db.update("DELETE FROM department WHERE id=?", id);
    audit(actor, "DELETE", id, String.valueOf(before.get("code")));
    return Map.of("deleted", true);
  }

  private Map<String, Object> snapshot(long id) {
    List<Map<String, Object>> rows = db.queryForList("SELECT code,name,parent_id,sort_no,remark,status FROM department WHERE id=?", id);
    if (rows.isEmpty()) throw new IllegalArgumentException("部门不存在");
    return rows.get(0);
  }
  private void must(SessionUser actor, String code) { if (!permissions.has(actor, code)) throw new AccessDeniedException("缺少权限：" + code); }
  private static String text(Object v) { return v == null ? "" : String.valueOf(v).trim(); }
  private static Long longOrNull(Object v) { return v == null || String.valueOf(v).isBlank() ? null : Long.valueOf(String.valueOf(v)); }
  private void audit(SessionUser actor, String action, long id, String detail) {
    db.update("INSERT INTO audit_log(user_id,action,resource,resource_id,detail,ip) VALUES(?,?,?,?,?,?)", actor.id(), action, "department", id, detail, ClientIp.resolve());
  }
}
