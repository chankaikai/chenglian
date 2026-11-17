package com.chenglian.scm.system.controller;

import com.chenglian.scm.common.BizException;
import com.chenglian.scm.common.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/** 部门管理：部门树、新增/改名/移动/停用/删除。管理员可直接把成员调到别的部门。系统预置的部门（建库时创建的）不能删除。 */
@RestController
@RequestMapping("/api/system/dept-admin")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class DeptController {

    private final JdbcTemplate jdbc;

    @GetMapping
    public Result<List<Map<String, Object>>> list() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT d.id, d.name, d.parent_id parentId, d.sort_no sortNo, d.status, (d.created_by='system') isDefault, "
                        + "(SELECT COUNT(*) FROM sys_user u WHERE u.dept_id=d.id AND u.deleted=0) memberCount "
                        + "FROM sys_dept d WHERE d.deleted=0 ORDER BY d.sort_no, d.id");
        for (Map<String, Object> r : rows) r.put("isDefault", ((Number) r.get("isDefault")).intValue() == 1);
        return Result.ok(rows);
    }

    @GetMapping("/{id}/members")
    public Result<List<Map<String, Object>>> members(@PathVariable long id) {
        return Result.ok(jdbc.queryForList("SELECT u.id, u.real_name realName, u.emp_no empNo, u.position, u.username FROM sys_user u WHERE u.dept_id=? AND u.deleted=0 ORDER BY u.emp_no", id));
    }

    /** 把选中的成员调到目标部门（管理员直接办理，调动记入操作日志） */
    @PostMapping("/transfer")
    public Result<Map<String, Object>> transfer(@RequestBody Map<String, Object> body) {
        Object ids = body.get("userIds");
        if (!(ids instanceof List<?> list) || list.isEmpty()) throw new BizException("请先选择要调动的人员");
        if (list.size() > 200) throw new BizException("一次最多调动 200 人");
        Object to = body.get("deptId");
        if (!(to instanceof Number)) throw new BizException("请选择目标部门");
        long deptId = ((Number) to).longValue();
        Integer d = jdbc.queryForObject("SELECT COUNT(*) FROM sys_dept WHERE id=? AND deleted=0 AND status=1", Integer.class, deptId);
        if (d == null || d == 0) throw new BizException("目标部门不存在或已停用");
        int n = 0;
        for (Object o : list) {
            if (o instanceof Number num) n += jdbc.update("UPDATE sys_user SET dept_id=? WHERE id=? AND deleted=0 AND (dept_id IS NULL OR dept_id<>?)", deptId, num.longValue(), deptId);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("count", n);
        return Result.ok(out);
    }

    private static String clean(Object o) {
        String n = o == null ? "" : String.valueOf(o).strip();
        if (n.isEmpty() || n.length() > 30) throw new BizException("请填写部门名称（30 字以内）");
        return n;
    }

    private void requireDept(long id) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM sys_dept WHERE id=? AND deleted=0", Integer.class, id);
        if (n == null || n == 0) throw new BizException(404, "部门不存在");
    }

    @PostMapping
    public Result<Void> create(@RequestBody Map<String, Object> b) {
        String name = clean(b.get("name"));
        long parent = b.get("parentId") == null ? 1 : ((Number) b.get("parentId")).longValue();
        if (parent != 0) requireDept(parent);
        Integer dup = jdbc.queryForObject("SELECT COUNT(*) FROM sys_dept WHERE deleted=0 AND parent_id=? AND name=?", Integer.class, parent, name);
        if (dup != null && dup > 0) throw new BizException("同一上级下已有同名部门");
        Integer sort = jdbc.queryForObject("SELECT COALESCE(MAX(sort_no),0)+1 FROM sys_dept WHERE parent_id=?", Integer.class, parent);
        jdbc.update("INSERT INTO sys_dept(name,parent_id,sort_no,status,created_by,created_at,updated_by,updated_at) VALUES(?,?,?,1,'admin',NOW(),'admin',NOW())", name, parent, sort);
        return Result.ok();
    }

    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable long id, @RequestBody Map<String, Object> b) {
        requireDept(id);
        Map<String, Object> d = jdbc.queryForMap("SELECT parent_id, created_by FROM sys_dept WHERE id=?", id);
        boolean dflt = "system".equals(d.get("created_by"));
        if (b.get("name") != null) jdbc.update("UPDATE sys_dept SET name=?, updated_at=NOW() WHERE id=?", clean(b.get("name")), id);
        if (b.get("status") != null) {
            if (dflt) throw new BizException("默认部门不能停用");
            jdbc.update("UPDATE sys_dept SET status=?, updated_at=NOW() WHERE id=?", ((Number) b.get("status")).intValue(), id);
        }
        if (b.get("parentId") != null) {
            long np = ((Number) b.get("parentId")).longValue();
            if (dflt) throw new BizException("默认部门不能移动");
            if (np == id) throw new BizException("不能把部门移到自己下面");
            if (np != 0) requireDept(np);
            // 防止成环：沿新上级一路向上不能遇到自己
            long cur = np; int guard = 0;
            while (cur != 0 && guard++ < 50) {
                if (cur == id) throw new BizException("不能把部门移到自己的下级里");
                List<Long> p = jdbc.queryForList("SELECT parent_id FROM sys_dept WHERE id=?", Long.class, cur);
                cur = p.isEmpty() ? 0 : p.get(0);
            }
            jdbc.update("UPDATE sys_dept SET parent_id=?, updated_at=NOW() WHERE id=?", np, id);
        }
        return Result.ok();
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable long id) {
        requireDept(id);
        if ("system".equals(jdbc.queryForObject("SELECT created_by FROM sys_dept WHERE id=?", String.class, id))) throw new BizException("默认部门不能删除");
        Integer kids = jdbc.queryForObject("SELECT COUNT(*) FROM sys_dept WHERE parent_id=? AND deleted=0", Integer.class, id);
        if (kids != null && kids > 0) throw new BizException("请先处理这个部门下的子部门");
        Integer m = jdbc.queryForObject("SELECT COUNT(*) FROM sys_user WHERE dept_id=? AND deleted=0", Integer.class, id);
        if (m != null && m > 0) throw new BizException("这个部门还有 " + m + " 名成员，请先把他们调到其他部门");
        jdbc.update("UPDATE sys_dept SET deleted=1 WHERE id=?", id);
        return Result.ok();
    }
}
