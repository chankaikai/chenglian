package com.chenglian.scm.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** 每次请求校验：账号仍启用、是否被其他地方登录挤下线（单点登录）、是否必须先改密码。 */
@Component
public class SessionGuard {

    public record Verdict(int status, String message) {}

    private final JdbcTemplate jdbc;
    private final com.chenglian.scm.console.ServiceFlags flags;

    public SessionGuard(JdbcTemplate jdbc, com.chenglian.scm.console.ServiceFlags flags) {
        this.jdbc = jdbc;
        this.flags = flags;
    }

    private record Row(int status, int sv, int mustChange, long at) {}

    /** 账号状态的短时缓存（5 秒）：每个请求都查库太费，缓存只用来「放行」；任何会被拒绝的判定都会回库复核，所以登录/改密后不会被旧缓存误伤。 */
    private final java.util.concurrent.ConcurrentHashMap<Long, Row> cache = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long TTL_MS = 5_000L;

    public void invalidate(Long userId) { if (userId != null) cache.remove(userId); }
    public void clear() { cache.clear(); }

    private Row load(Long userId) {
        List<Map<String, Object>> r = jdbc.queryForList("SELECT status, session_ver, must_change_pwd FROM sys_user WHERE id=? AND deleted=0", userId);
        if (r.isEmpty()) { cache.remove(userId); return null; }
        Map<String, Object> m = r.get(0);
        Row row = new Row(((Number) m.get("status")).intValue(), ((Number) m.get("session_ver")).intValue(), ((Number) m.get("must_change_pwd")).intValue(), System.currentTimeMillis());
        if (cache.size() > 5000) cache.clear();
        cache.put(userId, row);
        return row;
    }

    private Verdict judge(Row row, int tokenSv, String uri) {
        if (row == null) return new Verdict(401, "账号不存在，请重新登录");
        if (row.status() == 0) return new Verdict(401, "账号已被停用，请联系管理员");
        if (row.sv() != tokenSv) return new Verdict(401, "账号已在其他地方登录，当前会话已下线，请重新登录");
        if (row.mustChange() == 1 && !allowedWhileMustChange(uri)) return new Verdict(403, "首次登录请先修改初始密码");
        return null;
    }

    /** 返回 null 表示放行 */
    public Verdict check(LoginUser u, int tokenSv, String uri) {
        if (!flags.on(com.chenglian.scm.console.ServiceFlags.SERVICE_ALL) && !u.getRoles().contains("ADMIN")) {
            return new Verdict(401, "系统正在维护，暂时无法使用，请稍后再试");
        }
        Row row = cache.get(u.getUserId());
        boolean fresh = row != null && System.currentTimeMillis() - row.at() < TTL_MS;
        if (!fresh) row = load(u.getUserId());
        Verdict v = judge(row, tokenSv, uri);
        if (v != null && fresh) v = judge(load(u.getUserId()), tokenSv, uri);   // 缓存里的拒绝结果不可信，回库复核
        return v;
    }

    private static boolean allowedWhileMustChange(String uri) {
        return uri.equals("/api/auth/password") || uri.equals("/api/auth/me") || uri.equals("/api/auth/logout") || uri.equals("/api/profile");
    }
}
