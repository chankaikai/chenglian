package com.chenglian.scm.security;

import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 在线用户：每个已认证请求都会刷新「最近活动时间」。页面开着时每 25 秒左右就有一次实时刷新请求，
 * 所以 2 分钟内有过请求就算在线。只在内存里，后端重启后清空（用户下一次请求自动恢复）。
 */
@Component
public class OnlineTracker {

    public static final long ONLINE_MS = 120_000L;

    public static final class Presence {
        public final Long userId; public final String username; public final String realName; public final List<String> roles;
        public volatile String ip; public volatile LocalDateTime since; public volatile LocalDateTime lastSeen;
        public volatile String lastUri; public volatile long lastMs;
        Presence(Long id, String username, String realName, List<String> roles) {
            this.userId = id; this.username = username; this.realName = realName; this.roles = roles;
        }
    }

    private final Map<Long, Presence> map = new ConcurrentHashMap<>();
    private final IpGeo geo;

    public OnlineTracker(IpGeo geo) { this.geo = geo; }

    public void touch(LoginUser u, String ip, String uri) {
        long now = System.currentTimeMillis();
        Presence p = map.computeIfAbsent(u.getUserId(), k -> new Presence(u.getUserId(), u.getUsername(), u.getRealName(), List.copyOf(u.getRoles())));
        if (p.lastMs == 0 || now - p.lastMs > 5 * 60_000L) p.since = LocalDateTime.now();   // 隔了很久再来，算新一次在线
        p.ip = ip; p.lastMs = now; p.lastSeen = LocalDateTime.now();
        if (uri != null && !uri.startsWith("/api/events/") && !uri.equals("/api/auth/me")) p.lastUri = uri;
        geo.regionOf(ip);   // 提前触发归属地查询
    }

    public void remove(Long userId) { map.remove(userId); }

    public List<Map<String, Object>> online() {
        long now = System.currentTimeMillis();
        map.values().removeIf(p -> now - p.lastMs > 3600_000L);
        List<Presence> ps = new ArrayList<>(map.values());
        ps.removeIf(p -> now - p.lastMs > ONLINE_MS);
        ps.sort(Comparator.comparingLong((Presence p) -> p.lastMs).reversed());
        List<Map<String, Object>> out = new ArrayList<>();
        for (Presence p : ps) {
            Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("userId", p.userId); m.put("username", p.username); m.put("realName", p.realName); m.put("roles", p.roles);
            m.put("ip", p.ip); m.put("region", geo.regionOf(p.ip));
            m.put("since", p.since); m.put("lastSeen", p.lastSeen); m.put("lastUri", p.lastUri);
            m.put("idleSeconds", (now - p.lastMs) / 1000);
            out.add(m);
        }
        return out;
    }
}
