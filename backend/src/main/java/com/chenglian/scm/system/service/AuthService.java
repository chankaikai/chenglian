package com.chenglian.scm.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chenglian.scm.common.BizException;
import com.chenglian.scm.security.JwtUtil;
import com.chenglian.scm.security.LoginUser;
import com.chenglian.scm.system.entity.*;
import com.chenglian.scm.system.mapper.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.chenglian.scm.security.TotpUtil;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AuthService {

    private static final int MAX_FAIL = 5;
    /** 连续被锁定的时长：5分、10分、15分、30分、1小时、2小时、6小时，之后限制登录，只能由管理员重置密码 */
    private static final int[] LOCK_MINUTES = {5, 10, 15, 30, 60, 120, 360};
    private static final int TICKET_MINUTES = 5;
    private static final int TICKET_MAX_FAIL = 5;

    /** 两步验证的临时票据放 Redis（5 分钟过期），后端重启或多实例都不影响正在登录的人 */
    private record Pending(Long userId, String secret, boolean setup, boolean canSkip) {}
    private final com.chenglian.scm.cache.KvStore kv;
    private final com.chenglian.scm.security.RefreshTokens refreshTokens;

    private void putTicket(String ticket, Pending p) {
        kv.set("2fa:ticket:" + ticket, p.userId() + "|" + p.secret() + "|" + p.setup() + "|" + p.canSkip(), Duration.ofMinutes(TICKET_MINUTES));
    }

    private Pending ticket(String ticket) {
        String v = ticket == null || ticket.isBlank() ? null : kv.get("2fa:ticket:" + ticket);
        if (v == null) throw new BizException(401, "验证已超时，请重新输入密码登录");
        String[] a = v.split("\\|");
        return new Pending(Long.valueOf(a[0]), a[1], Boolean.parseBoolean(a[2]), Boolean.parseBoolean(a[3]));
    }

    private void dropTicket(String ticket) {
        kv.del("2fa:ticket:" + ticket);
        kv.del("2fa:fail:" + ticket);
    }

    private final SysUserMapper userMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleMapper roleMapper;
    private final SysLoginLogMapper loginLogMapper;
    private final PasswordEncoder encoder;
    private static final String DUMMY_HASH = "$2a$10$7EqJtq98hPqEX7fNZaFWoOhi5BzqZq1p5uK8Z8wQYk1wq1s1Y9Z0e";
    private final JwtUtil jwtUtil;
    private final JdbcTemplate jdbc;
    private final com.chenglian.scm.security.IpGeo geo;
    private final AccountRules rules;
    private final RecoveryCodes recovery;
    private final com.chenglian.scm.console.ServiceFlags flags;

    /** 支持 个人ID / 工号 / 手机号 / 身份证号 + 密码登录 */
    private SysUser find(String ident) {
        String k = ident.trim();
        return userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .and(q -> q.eq(SysUser::getUsername, k).or().eq(SysUser::getEmpNo, k).or().eq(SysUser::getPhone, k).or().eq(SysUser::getIdCard, k.toUpperCase()))
                .and(w -> w.isNull(SysUser::getExitState).or().ne(SysUser::getExitState, "GONE")).last("LIMIT 1"));
    }

    private static String remain(LocalDateTime until) {
        long m = Math.max(1, Duration.between(LocalDateTime.now(), until).toMinutes() + 1);
        return m >= 60 ? (m / 60) + " 小时 " + (m % 60) + " 分钟" : m + " 分钟";
    }

    public Map<String, Object> login(String ident, String password, String ip) {
        SysUser u = find(ident);
        if (u == null) {
            log(ident, false, "账号不存在", ip);
            encoder.matches(password == null ? "" : password, DUMMY_HASH);   // 和存在的账号耗时一致，防止靠响应时间猜账号
            throw new BizException(401, "账号或密码错误");   // 对外不区分「账号不存在」和「密码错」，防止被用来枚举账号
        }
        if (u.getStatus() != null && u.getStatus() == 0) {
            log(u.getUsername(), false, "账号已禁用", ip);
            throw new BizException(403, "账号已被禁用，请联系管理员");
        }
        if (u.getPermLocked() != null && u.getPermLocked() == 1) {
            log(u.getUsername(), false, "账号限制登录", ip);
            throw new BizException(403, "账号因多次输错密码已被限制登录，请联系管理员重置密码");
        }
        if (u.getLockedUntil() != null && u.getLockedUntil().isAfter(LocalDateTime.now())) {
            log(u.getUsername(), false, "账号锁定中", ip);
            throw new BizException(403, "密码错误次数过多，账号已锁定，请 " + remain(u.getLockedUntil()) + " 后再试");
        }
        if (!encoder.matches(password, u.getPassword())) {
            int fails = (u.getLoginFailCount() == null ? 0 : u.getLoginFailCount()) + 1;
            log(u.getUsername(), false, "密码错误", ip);
            if (fails < MAX_FAIL) {
                jdbc.update("UPDATE sys_user SET login_fail_count=? WHERE id=?", fails, u.getId());
                throw new BizException(401, "账号或密码错误");
            }
            int level = u.getLockLevel() == null ? 0 : u.getLockLevel();
            if (level >= LOCK_MINUTES.length) {
                jdbc.update("UPDATE sys_user SET login_fail_count=0, perm_locked=1 WHERE id=?", u.getId());
                throw new BizException(403, "账号已被限制登录，请联系管理员重置密码");
            }
            LocalDateTime until = LocalDateTime.now().plusMinutes(LOCK_MINUTES[level]);
            jdbc.update("UPDATE sys_user SET login_fail_count=0, lock_level=?, locked_until=? WHERE id=?", level + 1, until, u.getId());
            throw new BizException(403, "密码连续错误 5 次，账号已锁定 " + LOCK_MINUTES[level] + " 分钟");
        }

        List<SysRole> roles = rolesOf(u.getId());
        if (!flags.on(com.chenglian.scm.console.ServiceFlags.SERVICE_ALL) && roles.stream().noneMatch(r -> "ADMIN".equals(r.getCode()))) {
            log(u.getUsername(), false, "系统维护中", ip);
            throw new BizException(403, "系统正在维护，暂时无法登录，请稍后再试");
        }
        boolean demo = u.getDemoFlag() != null && u.getDemoFlag() == 1;
        boolean forced = u.getForce2fa() != null && u.getForce2fa() == 1;
        if (!demo && (forced || AccountRules.requires2fa(codesOf(roles)))) {
            boolean enabled = u.getTwofaEnabled() != null && u.getTwofaEnabled() == 1 && u.getTwofaSecret() != null;
            String secret = enabled ? u.getTwofaSecret() : TotpUtil.newSecret();
            String ticket = UUID.randomUUID().toString().replace("-", "");
            putTicket(ticket, new Pending(u.getId(), secret, !enabled, !enabled && !forced));
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("step", enabled ? "2FA" : "2FA_SETUP");
            r.put("ticket", ticket);
            if (!enabled) {
                // 因角色要求而（非管理员单独强制）尚未绑定的账号，允许先跳过，下次登录再提示
                r.put("canSkip", !forced);
                r.put("secret", secret);
                r.put("otpauth", TotpUtil.uri("澄链", u.getUsername(), secret));
            }
            return r;
        }
        return finish(u, roles, ip);
    }

    public Map<String, Object> verify2fa(String ticket, String code, String ip) {
        Pending p = ticket(ticket);
        boolean viaRecovery = !p.setup() && recovery.consume(p.userId(), code);
        if (!viaRecovery && !TotpUtil.verify(p.secret(), code == null ? "" : code.trim())) {
            if (kv.incr("2fa:fail:" + ticket, Duration.ofMinutes(TICKET_MINUTES)) >= TICKET_MAX_FAIL) {
                dropTicket(ticket);
                throw new BizException(401, "验证码错误次数过多，请重新输入密码登录");
            }
            throw new BizException(401, "验证码不正确，请查看验证器中的最新 6 位数字（也可输入一个备用恢复码）");
        }
        dropTicket(ticket);
        SysUser u = userMapper.selectById(p.userId());
        if (p.setup()) {
            jdbc.update("UPDATE sys_user SET twofa_secret=?, twofa_enabled=1 WHERE id=?", p.secret(), u.getId());
        }
        return finish(u, rolesOf(u.getId()), ip);
    }

    /** 跳过 2FA 绑定：仅限「角色要求但尚未绑定、且管理员没有单独强制」的账号；已绑定的账号必须验证 */
    public Map<String, Object> skip2fa(String ticket, String ip) {
        Pending p = ticket(ticket);
        if (!p.setup() || !p.canSkip()) throw new BizException(403, "该账号必须完成两步验证");
        dropTicket(ticket);
        SysUser u = userMapper.selectById(p.userId());
        return finish(u, rolesOf(u.getId()), ip);
    }

    private Map<String, Object> finish(SysUser u, List<SysRole> roles, String ip) {
        // 单点登录：版本号 +1，之前签发的 token 全部失效
        jdbc.update("UPDATE sys_user SET login_fail_count=0, lock_level=0, locked_until=NULL, last_login_at=NOW(), last_login_ip=?, session_ver=session_ver+1 WHERE id=?", ip, u.getId());
        Integer sv = jdbc.queryForObject("SELECT session_ver FROM sys_user WHERE id=?", Integer.class, u.getId());
        log(u.getUsername(), true, "登录成功", ip);
        LoginUser lu = new LoginUser(u.getId(), u.getUsername(), u.getRealName(), codesOf(roles));
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("id", u.getId());
        user.put("username", u.getUsername());
        user.put("realName", u.getRealName());
        user.put("roles", lu.getRoles());
        user.put("roleNames", roles.stream().map(SysRole::getName).toList());
        user.put("rolePerms", permsOf(roles));
        user.put("mustChangePwd", u.getMustChangePwd() != null && u.getMustChangePwd() == 1);
        user.put("demo", u.getDemoFlag() != null && u.getDemoFlag() == 1);
        Integer pd = jdbc.queryForObject("SELECT COUNT(*) FROM sys_user_profile WHERE user_id=? AND done=1", Integer.class, u.getId());
        user.put("profileDone", pd != null && pd > 0);
        user.put("hasAvatar", Boolean.TRUE.equals(jdbc.queryForObject("SELECT COUNT(*)>0 FROM sys_user_profile WHERE user_id=? AND avatar_file_id IS NOT NULL", Boolean.class, u.getId())));
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("step", "OK");
        r.put("token", jwtUtil.generate(lu, sv == null ? 0 : sv));
        // 免登录刷新令牌：高权限（需要 2FA 的）角色不发，每次过期都要重新验证
        boolean strong = AccountRules.requires2fa(lu.getRoles()) || (u.getForce2fa() != null && u.getForce2fa() == 1);
        if (!strong) r.put("refreshToken", refreshTokens.issue(u.getId(), sv == null ? 0 : sv));
        r.put("user", user);
        return r;
    }

    /** 用刷新令牌换新的访问令牌：账号须仍可用、会话版本未变（没被踢下线/改过密码），维护期间只放行管理员。 */
    public Map<String, Object> refresh(String token) {
        com.chenglian.scm.security.RefreshTokens.Entry e = refreshTokens.verify(token);
        if (e == null) throw new BizException(401, "免登录已失效，请重新登录");
        SysUser u = userMapper.selectById(e.userId());
        Integer gone = u == null ? 1 : jdbc.queryForObject("SELECT deleted FROM sys_user WHERE id=?", Integer.class, u.getId());
        if (u == null || (gone != null && gone == 1) || u.getStatus() == null || u.getStatus() != 1
                || u.getSessionVer() == null || u.getSessionVer() != e.sessionVer()) {
            refreshTokens.revoke(token);
            throw new BizException(401, "免登录已失效，请重新登录");
        }
        List<SysRole> roles = rolesOf(u.getId());
        if (!flags.on(com.chenglian.scm.console.ServiceFlags.SERVICE_ALL) && roles.stream().noneMatch(r -> "ADMIN".equals(r.getCode()))) {
            throw new BizException(403, "系统正在维护，暂时无法登录，请稍后再试");
        }
        LoginUser lu = new LoginUser(u.getId(), u.getUsername(), u.getRealName(), codesOf(roles));
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("token", jwtUtil.generate(lu, e.sessionVer()));
        r.put("refreshToken", refreshTokens.rotate(token, e));
        return r;
    }

    public void revokeRefresh(String token) { refreshTokens.revoke(token); }

    /** 换用户名后重新签发 token（会话版本不变） */
    public String reissue(Long userId) {
        SysUser u = userMapper.selectById(userId);
        Integer sv = jdbc.queryForObject("SELECT session_ver FROM sys_user WHERE id=?", Integer.class, userId);
        List<SysRole> roles = rolesOf(userId);
        return jwtUtil.generate(new LoginUser(u.getId(), u.getUsername(), u.getRealName(), codesOf(roles)), sv == null ? 0 : sv);
    }

    /** 自定义角色同时带上它沿用的内置角色代码，后端各处的角色判断因此对它同样生效。 */
    static List<String> codesOf(List<SysRole> roles) {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        for (SysRole r : roles) { out.add(r.getCode()); if (r.getBaseCode() != null && !r.getBaseCode().isBlank()) out.add(r.getBaseCode()); }
        return new ArrayList<>(out);
    }

    /** 角色限定的业务模块：内置角色代码 → 模块列表；没有限制的不出现。 */
    static Map<String, List<String>> permsOf(List<SysRole> roles) {
        Map<String, List<String>> m = new LinkedHashMap<>();
        for (SysRole r : roles) {
            if (r.getPerms() == null || r.getPerms().isBlank()) continue;
            List<String> l = List.of(r.getPerms().split(","));
            m.put(r.getCode(), l);
            if (r.getBaseCode() != null && !r.getBaseCode().isBlank()) m.put(r.getBaseCode(), l);
        }
        return m;
    }

    public List<SysRole> rolesOf(Long userId) {
        List<Long> ids = userRoleMapper.selectList(
                new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, userId))
                .stream().map(SysUserRole::getRoleId).toList();
        return ids.isEmpty() ? List.of() : roleMapper.selectBatchIds(ids);
    }

    private void log(String username, boolean ok, String msg, String ip) {
        SysLoginLog l = new SysLoginLog();
        l.setUsername(username);
        l.setSuccess(ok ? 1 : 0);
        l.setMessage(msg);
        l.setIp(ip);
        l.setIpRegion(geo.regionOf(ip));
        l.setCreatedAt(LocalDateTime.now());
        loginLogMapper.insert(l);
    }
}
