package com.chenglian.scm.system.controller;

import com.chenglian.scm.common.BizException;
import com.chenglian.scm.common.Result;
import com.chenglian.scm.security.LoginUser;
import com.chenglian.scm.system.entity.SysUser;
import com.chenglian.scm.system.mapper.SysUserMapper;
import com.chenglian.scm.system.DemoInitializer;
import com.chenglian.scm.system.service.AccountRules;
import com.chenglian.scm.system.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Validated
public class AuthController {

    private final AuthService authService;
    private final SysUserMapper userMapper;
    private final PasswordEncoder encoder;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    @org.springframework.beans.factory.annotation.Value("${scm.demo.enabled:true}")
    private boolean demoEnabled;

    @Data
    public static class LoginReq {
        @NotBlank(message = "请填写个人ID / 工号 / 手机号 / 身份证号")
        private String username;
        @NotBlank(message = "请填写密码")
        private String password;
    }

    @Data
    public static class PwdReq {
        @NotBlank(message = "请填写原密码")
        private String oldPassword;
        @NotBlank(message = "请填写新密码")
        private String newPassword;
    }

    @GetMapping("/health")
    public Result<String> health() {
        return Result.ok("UP");
    }

    @PostMapping("/auth/login")
    public Result<Map<String, Object>> login(@RequestBody @Validated LoginReq req, HttpServletRequest http) {
        return Result.ok(authService.login(req.getUsername(), req.getPassword(), com.chenglian.scm.security.ClientIp.of(http)));
    }

    @PostMapping("/auth/refresh")
    public Result<Map<String, Object>> refresh(@RequestBody Map<String, String> b) {
        return Result.ok(authService.refresh(b.get("refreshToken")));
    }

    @PostMapping("/auth/refresh/revoke")
    public Result<Void> revokeRefresh(@RequestBody Map<String, String> b) {
        authService.revokeRefresh(b.get("refreshToken"));
        return Result.ok();
    }

    @PostMapping("/auth/2fa/skip")
    public Result<Map<String, Object>> skip2fa(@RequestBody Map<String, String> b, HttpServletRequest req) {
        return Result.ok(authService.skip2fa(b.get("ticket"), com.chenglian.scm.security.ClientIp.of(req)));
    }

    @PostMapping("/auth/2fa/verify")
    public Result<Map<String, Object>> verify2fa(@RequestBody Map<String, String> b, HttpServletRequest http) {
        return Result.ok(authService.verify2fa(b.get("ticket"), b.get("code"), com.chenglian.scm.security.ClientIp.of(http)));
    }

    @PostMapping("/auth/logout")
    public Result<Void> logout() {
        return Result.ok();
    }

    @GetMapping("/auth/demo-accounts")
    public Result<Map<String, Object>> demoAccounts() {
        return Result.ok(Map.of("enabled", demoEnabled,
                "password", DemoInitializer.PASSWORD,
                "accounts", demoEnabled ? jdbc.queryForList("SELECT u.username, u.real_name AS realName, "
                        + "(SELECT GROUP_CONCAT(r.name) FROM sys_user_role ur JOIN sys_role r ON r.id=ur.role_id WHERE ur.user_id=u.id) AS roleName "
                        + "FROM sys_user u WHERE u.demo_flag=1 AND u.deleted=0 AND u.status=1 ORDER BY u.id") : java.util.List.of()));
    }

    @GetMapping("/auth/me")
    public Result<Map<String, Object>> me(@AuthenticationPrincipal LoginUser u) {
        return Result.ok(Map.of("id", u.getUserId(), "username", u.getUsername(),
                "realName", u.getRealName(), "roles", u.getRoles()));
    }

    @PostMapping("/auth/password")
    public Result<Void> changePassword(@AuthenticationPrincipal LoginUser u, @RequestBody @Validated PwdReq req) {
        SysUser user = userMapper.selectById(u.getUserId());
        if (!encoder.matches(req.getOldPassword(), user.getPassword())) {
            throw new BizException("原密码不正确");
        }
        AccountRules.checkPassword(req.getNewPassword(), user.getUsername());
        if (req.getNewPassword().equals(req.getOldPassword())) {
            throw new BizException("新密码不能与原密码相同");
        }
        jdbc.update("UPDATE sys_user SET password=?, must_change_pwd=0 WHERE id=?", encoder.encode(req.getNewPassword()), user.getId());
        return Result.ok();
    }
}
