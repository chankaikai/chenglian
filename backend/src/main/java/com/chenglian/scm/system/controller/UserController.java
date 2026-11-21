package com.chenglian.scm.system.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.chenglian.scm.common.BizException;
import com.chenglian.scm.common.Result;
import com.chenglian.scm.system.entity.SysRole;
import com.chenglian.scm.system.entity.SysUser;
import com.chenglian.scm.system.entity.SysUserRole;
import com.chenglian.scm.system.mapper.SysUserMapper;
import com.chenglian.scm.system.mapper.SysUserRoleMapper;
import com.chenglian.scm.system.service.AccountRules;
import com.chenglian.scm.system.service.AuthService;
import com.chenglian.scm.system.service.EmpNoService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/system/users")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class UserController {

    private static final String DEFAULT_PASSWORD = "Chenglian@123";

    private final SysUserMapper userMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final AuthService authService;
    private final PasswordEncoder encoder;
    private final AccountRules rules;
    private final EmpNoService empNos;
    private final com.chenglian.scm.chat.ChatService chat;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final com.chenglian.scm.system.service.UserPurgeService purger;
    private final com.chenglian.scm.cloud.CloudService cloud;
    private final com.chenglian.scm.system.service.RecoveryCodes recovery;

    @GetMapping
    public Result<Page<SysUser>> page(@RequestParam(defaultValue = "1") long current,
                                      @RequestParam(defaultValue = "10") long size,
                                      @RequestParam(required = false) String keyword) {
        LambdaQueryWrapper<SysUser> w = new LambdaQueryWrapper<SysUser>().orderByDesc(SysUser::getId);
        if (keyword != null && !keyword.isBlank()) {
            w.and(q -> q.like(SysUser::getUsername, keyword).or().like(SysUser::getRealName, keyword));
        }
        Page<SysUser> p = userMapper.selectPage(new Page<>(current, Math.min(size, 200)), w);
        p.getRecords().forEach(u -> {
            List<SysRole> roles = authService.rolesOf(u.getId());
            u.setRoleIds(roles.stream().map(SysRole::getId).toList());
            u.setRoleNames(roles.stream().map(SysRole::getName).toList());
            u.setIdCard(AccountRules.mask(u.getIdCard()));
        });
        return Result.ok(p);
    }

    private void normalize(SysUser u, Long self, String oldIdCard) {
        u.setEmpNo(blank(u.getEmpNo()));
        u.setPhone(blank(u.getPhone()));
        u.setIdCard(u.getIdCard() == null || u.getIdCard().isBlank() ? null : u.getIdCard().trim().toUpperCase());
        AccountRules.checkPhone(u.getPhone());
        if (!java.util.Objects.equals(u.getIdCard(), oldIdCard)) AccountRules.checkIdCard(u.getIdCard());   // 没改的老数据不拦
        AccountRules.checkEmail(u.getEmail());
        AccountRules.checkPosition(u.getPosition());
        if (u.getGender() != null && !u.getGender().isBlank() && !u.getGender().matches("[MF]")) throw new BizException("性别只能是男或女");
        rules.requireFree("工号", u.getEmpNo(), self);
        rules.requireFree("手机号", u.getPhone(), self);
        rules.requireFree("身份证号", u.getIdCard(), self);
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    @PostMapping
    @Transactional
    public Result<Long> create(@RequestBody SysUser u) {
        AccountRules.checkRealName(u.getRealName());
        u.setRealName(u.getRealName().strip());
        u.setEmpNo(null);   // 工号由系统自动生成：字母+入职日期+4位流水
        normalize(u, null, null);
        u.setEmpNo(empNos.next());
        // 个人ID 由系统分配（CL + 16 位十六进制），用户之后可自行修改
        String name = u.getUsername() == null || u.getUsername().isBlank() ? null : u.getUsername().trim();
        if (name != null) {
            AccountRules.checkUsername(name);
            if (rules.taken(name, null) || rules.frozen(name, null)) throw new BizException("个人ID「" + name + "」已被使用");
        } else {
            do { name = AccountRules.newUsername(); } while (rules.taken(name, null));
        }
        u.setUsername(name);
        u.setId(null);
        if (u.getPassword() != null && !u.getPassword().isBlank()) AccountRules.checkPassword(u.getPassword(), name);
        requireDeptAndRoles(u.getDeptId(), u.getRoleIds());
        u.setPassword(encoder.encode(u.getPassword() == null || u.getPassword().isBlank()
                ? DEFAULT_PASSWORD : u.getPassword()));
        u.setStatus(u.getStatus() == null ? 1 : u.getStatus());
        if (u.getDeptId() == null) u.setDeptId(1L); // 没选部门：进入默认部门
        u.setLoginFailCount(0);
        u.setMustChangePwd(1);
        u.setDemoFlag(0);
        userMapper.insert(u);
        saveRoles(u.getId(), u.getRoleIds());
        chat.syncAll();
        return Result.ok(u.getId());
    }

    @PutMapping("/{id}")
    @Transactional
    public Result<Void> update(@PathVariable Long id, @RequestBody SysUser u) {
        SysUser old = userMapper.selectById(id);
        if (old == null) throw new BizException(404, "用户不存在");
        if (u.getRealName() != null) { AccountRules.checkRealName(u.getRealName()); old.setRealName(u.getRealName().strip()); }
        requireDeptAndRoles(u.getDeptId(), u.getRoleIds());
        if (u.getIdCard() != null && u.getIdCard().contains("*")) u.setIdCard(old.getIdCard());
        normalize(u, id, old.getIdCard());
        old.setPhone(u.getPhone());
        old.setEmail(u.getEmail());
        old.setDeptId(u.getDeptId());
        if (u.getIdCard() != null) old.setIdCard(u.getIdCard());
        if (u.getGender() != null) old.setGender(u.getGender());
        if (u.getPosition() != null) old.setPosition(u.getPosition());
        if (u.getStatus() != null) {
            if ("admin".equals(old.getUsername()) && u.getStatus() == 0) throw new BizException("内置管理员账号不能停用");
            if (u.getStatus() == 0 && id.equals(com.chenglian.scm.security.CurrentUser.get().getUserId())) throw new BizException("不能停用自己的账号，否则你会被锁在系统外面");
            if (u.getStatus() != 0 && u.getStatus() != 1) throw new BizException("状态只能是启用或停用");
            old.setStatus(u.getStatus());
        }
        userMapper.updateById(old);
        if (u.getRoleIds() != null) saveRoles(id, u.getRoleIds());
        chat.syncAll();
        return Result.ok();
    }

    @PostMapping("/{id}/reset-password")
    public Result<String> reset(@PathVariable Long id) {
        SysUser u = userMapper.selectById(id);
        if (u == null) throw new BizException(404, "用户不存在");
        // 重置后：默认密码、必须首次改密、清除所有锁定、踢下线
        jdbc.update("UPDATE sys_user SET password=?, must_change_pwd=?, login_fail_count=0, lock_level=0, perm_locked=0, locked_until=NULL, session_ver=session_ver+1 WHERE id=?",
                encoder.encode(DEFAULT_PASSWORD), u.getDemoFlag() != null && u.getDemoFlag() == 1 ? 0 : 1, id);
        return Result.ok(DEFAULT_PASSWORD);
    }

    @PostMapping("/{id}/unlock")
    public Result<Void> unlock(@PathVariable Long id) {
        jdbc.update("UPDATE sys_user SET login_fail_count=0, lock_level=0, perm_locked=0, locked_until=NULL WHERE id=?", id);
        return Result.ok();
    }

    /** 批量/单独强制 2FA：ids 指定账号，all=true 表示全部非演示账号；on=false 取消强制（角色本身要求的仍然要求）。 */
    @PostMapping("/force-2fa")
    public Result<Map<String, Object>> force2fa(@RequestBody Map<String, Object> b) {
        boolean on = !Boolean.FALSE.equals(b.get("on"));
        List<Long> ids = new ArrayList<>();
        if (Boolean.TRUE.equals(b.get("all"))) ids.addAll(jdbc.queryForList("SELECT id FROM sys_user WHERE deleted=0 AND demo_flag=0", Long.class));
        else if (b.get("ids") instanceof List<?> l) for (Object o : l) ids.add(((Number) o).longValue());
        if (ids.isEmpty()) throw new BizException("请先选择账号");
        int n = 0;
        for (Long id : ids) {
            n += jdbc.update("UPDATE sys_user SET force_2fa=? WHERE id=? AND deleted=0", on ? 1 : 0, id);
            // 还没绑定验证器的账号立即下线，下次登录就会被引导绑定
            if (on) jdbc.update("UPDATE sys_user SET session_ver=session_ver+1 WHERE id=? AND twofa_enabled=0", id);
        }
        return Result.ok(Map.of("count", n));
    }

    /** 手机丢失等情况：清除 2FA 绑定，用户下次登录重新绑定 */
    @PostMapping("/{id}/reset-2fa")
    public Result<Void> reset2fa(@PathVariable Long id) {
        jdbc.update("UPDATE sys_user SET twofa_enabled=0, twofa_secret=NULL, session_ver=session_ver+1 WHERE id=?", id);
        recovery.clear(id);
        return Result.ok();
    }

    /**
     * 彻底删除用户：释放账号、手机号、证件号、工号，避免新旧人员信息重叠。
     * 历史单据和审计记录里存的是账号文字，保持原样；删除前会把账号和姓名存档，方便以后查是谁。
     */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        List<java.util.Map<String, Object>> l = jdbc.queryForList("SELECT id, username, real_name FROM sys_user WHERE id=?", id);
        if (l.isEmpty()) throw new BizException(404, "用户不存在");
        String username = String.valueOf(l.get(0).get("username"));
        if ("admin".equals(username)) throw new BizException("内置管理员账号不能删除");
        if (id.equals(com.chenglian.scm.security.CurrentUser.get().getUserId())) throw new BizException("不能删除自己");
        Integer otherAdmins = jdbc.queryForObject("SELECT COUNT(*) FROM sys_user u JOIN sys_user_role ur ON ur.user_id=u.id JOIN sys_role r ON r.id=ur.role_id "
                + "WHERE r.code='ADMIN' AND u.status=1 AND u.id<>?", Integer.class, id);
        Integer isAdmin = jdbc.queryForObject("SELECT COUNT(*) FROM sys_user_role ur JOIN sys_role r ON r.id=ur.role_id WHERE ur.user_id=? AND r.code='ADMIN'", Integer.class, id);
        if (isAdmin != null && isAdmin > 0 && (otherAdmins == null || otherAdmins == 0)) throw new BizException("这是最后一个可用的管理员，不能删除");
        cloud.releaseUser(id);   // 一并释放其云上云空间
        purger.purge(id, com.chenglian.scm.security.CurrentUser.get().getUsername());
        return Result.ok();
    }

    private void requireDeptAndRoles(Long deptId, List<Long> roleIds) {
        if (deptId != null) {
            Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM sys_dept WHERE id=? AND deleted=0", Integer.class, deptId);
            if (n == null || n == 0) throw new BizException("所选部门不存在，可能已被删除，请刷新后重新选择");
        }
        if (roleIds != null && !roleIds.isEmpty()) {
            Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM sys_role WHERE id IN (" + String.join(",", java.util.Collections.nCopies(roleIds.size(), "?")) + ")", Integer.class, roleIds.toArray());
            if (n == null || n != roleIds.stream().distinct().count()) throw new BizException("所选角色里有不存在的，请刷新后重新选择");
        }
    }

    private void saveRoles(Long userId, List<Long> roleIds) {
        userRoleMapper.delete(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, userId));
        if (roleIds != null) {
            roleIds.stream().distinct().forEach(r -> userRoleMapper.insert(new SysUserRole(null, userId, r)));
        }
    }
}
