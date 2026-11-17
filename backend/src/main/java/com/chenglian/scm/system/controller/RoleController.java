package com.chenglian.scm.system.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chenglian.scm.common.BizException;
import com.chenglian.scm.common.Result;
import com.chenglian.scm.system.entity.SysDept;
import com.chenglian.scm.system.entity.SysRole;
import com.chenglian.scm.system.mapper.SysDeptMapper;
import com.chenglian.scm.system.mapper.SysRoleMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/** 角色管理：管理员和总经理可以新增自定义角色、调整角色可见的业务模块与数据范围。 */
@RestController
@RequestMapping("/api/system")
@RequiredArgsConstructor
public class RoleController {

    static final List<String> MODULES = List.of("purchase", "assembly", "sales", "finance", "plan", "wms", "master");
    private static final Set<String> NO_BASE = Set.of("ADMIN");

    private final SysRoleMapper roleMapper;
    private final SysDeptMapper deptMapper;
    private final JdbcTemplate jdbc;

    @GetMapping("/roles")
    public Result<List<SysRole>> roles() {
        return Result.ok(roleMapper.selectList(new LambdaQueryWrapper<SysRole>().orderByAsc(SysRole::getId)));
    }

    private static String cleanPerms(Object o) {
        if (!(o instanceof List<?> l) || l.isEmpty()) return null;
        List<String> out = new ArrayList<>();
        for (Object x : l) if (MODULES.contains(String.valueOf(x)) && !out.contains(String.valueOf(x))) out.add(String.valueOf(x));
        return out.isEmpty() ? null : String.join(",", out);
    }

    @PostMapping("/roles")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Void> create(@RequestBody Map<String, Object> b) {
        String name = b.get("name") == null ? "" : String.valueOf(b.get("name")).strip();
        if (name.isEmpty() || name.length() > 30) throw new BizException("请填写角色名称（30 字以内）");
        Integer dup = jdbc.queryForObject("SELECT COUNT(*) FROM sys_role WHERE deleted=0 AND name=?", Integer.class, name);
        if (dup != null && dup > 0) throw new BizException("已有同名角色");
        String base = b.get("baseCode") == null ? "" : String.valueOf(b.get("baseCode"));
        SysRole baseRole = roleMapper.selectOne(new LambdaQueryWrapper<SysRole>().eq(SysRole::getCode, base).eq(SysRole::getCustom, 0));
        if (baseRole == null || NO_BASE.contains(base)) throw new BizException("请选择一个内置的业务角色作为权限模板（不能以管理员或总经理为模板）");
        SysRole r = new SysRole();
        r.setCode("C_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase());
        r.setName(name);
        r.setDescription(b.get("description") == null ? "" : String.valueOf(b.get("description")));
        r.setDataScope(b.get("dataScope") == null ? baseRole.getDataScope() : String.valueOf(b.get("dataScope")));
        r.setStatus(1);
        r.setBaseCode(base);
        r.setPerms(cleanPerms(b.get("perms")));
        r.setCustom(1);
        roleMapper.insert(r);
        return Result.ok();
    }

    @PutMapping("/roles/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Void> updateRole(@PathVariable Long id, @RequestBody Map<String, Object> b) {
        SysRole old = roleMapper.selectById(id);
        if (old == null) throw new BizException(404, "角色不存在");
        boolean builtinTop = NO_BASE.contains(old.getCode());
        if (b.containsKey("description")) old.setDescription(b.get("description") == null ? "" : String.valueOf(b.get("description")));
        if (b.get("dataScope") != null) old.setDataScope(String.valueOf(b.get("dataScope")));
        if (b.get("status") != null && !builtinTop) old.setStatus(((Number) b.get("status")).intValue());
        if (b.containsKey("perms") && !builtinTop) old.setPerms(cleanPerms(b.get("perms")));
        if (old.getCustom() != null && old.getCustom() == 1 && b.get("name") != null && !String.valueOf(b.get("name")).isBlank()) old.setName(String.valueOf(b.get("name")).strip());
        roleMapper.updateById(old);
        return Result.ok();
    }

    @DeleteMapping("/roles/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Void> delete(@PathVariable Long id) {
        SysRole r = roleMapper.selectById(id);
        if (r == null) throw new BizException(404, "角色不存在");
        if (r.getCustom() == null || r.getCustom() != 1) throw new BizException("内置角色不能删除，可以停用");
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM sys_user_role WHERE role_id=?", Integer.class, id);
        if (n != null && n > 0) throw new BizException("还有 " + n + " 个账号在使用这个角色，请先改派后再删除");
        roleMapper.deleteById(id);
        return Result.ok();
    }

    @GetMapping("/depts")
    public Result<List<SysDept>> depts() {
        return Result.ok(deptMapper.selectList(new LambdaQueryWrapper<SysDept>().orderByAsc(SysDept::getSortNo)));
    }
}
