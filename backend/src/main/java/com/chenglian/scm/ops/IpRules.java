package com.chenglian.scm.ops;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.util.List;

/** IP 白名单规则：单个 IP 或 IPv4 CIDR；规则读取缓存 10 秒 */
@Component
@RequiredArgsConstructor
public class IpRules {

    private final JdbcTemplate jdbc;
    private final OpsConfig config;
    private volatile List<String> rules = List.of();
    private volatile long loadedAt = 0;

    public void refresh() {
        loadedAt = 0;
    }

    private List<String> rules() {
        if (System.currentTimeMillis() - loadedAt > 10_000) {
            try {
                rules = jdbc.queryForList("SELECT cidr FROM sys_ip_whitelist WHERE enabled=1", String.class);
            } catch (Exception ignored) {
                // 保持旧规则
            }
            loadedAt = System.currentTimeMillis();
        }
        return rules;
    }

    public boolean enforced() {
        return config.on("ip_whitelist_enabled", false) && !rules().isEmpty();
    }

    /** 本机回环地址始终放行，避免把运维锁在容器外 */
    public boolean allowed(String ip) {
        if (ip == null) return false;
        if ("127.0.0.1".equals(ip) || "::1".equals(ip) || "0:0:0:0:0:0:0:1".equals(ip)) return true;
        return matchAny(rules(), ip);
    }

    public static boolean matchAny(List<String> list, String ip) {
        for (String r : list) if (match(r, ip)) return true;
        return false;
    }

    public static boolean match(String rule, String ip) {
        try {
            rule = rule.trim();
            if (!rule.contains("/")) return rule.equalsIgnoreCase(ip);
            String[] p = rule.split("/");
            int bits = Integer.parseInt(p[1]);
            byte[] a = InetAddress.getByName(p[0]).getAddress(), b = InetAddress.getByName(ip).getAddress();
            if (a.length != 4 || b.length != 4 || bits < 0 || bits > 32) return false;   // CIDR 只支持 IPv4
            int ia = ((a[0] & 255) << 24) | ((a[1] & 255) << 16) | ((a[2] & 255) << 8) | (a[3] & 255);
            int ib = ((b[0] & 255) << 24) | ((b[1] & 255) << 16) | ((b[2] & 255) << 8) | (b[3] & 255);
            int mask = bits == 0 ? 0 : -1 << (32 - bits);
            return (ia & mask) == (ib & mask);
        } catch (Exception e) {
            return false;
        }
    }

    /** 校验写入的规则格式：IPv4/IPv6 单地址或 IPv4 CIDR */
    public static boolean valid(String rule) {
        try {
            if (rule.contains("/")) {
                String[] p = rule.split("/");
                int bits = Integer.parseInt(p[1]);
                return p.length == 2 && bits >= 0 && bits <= 32 && InetAddress.getByName(p[0]).getAddress().length == 4 && p[0].matches("[0-9.]+");
            }
            return rule.matches("[0-9a-fA-F:.]{3,45}") && InetAddress.getByName(rule) != null;
        } catch (Exception e) {
            return false;
        }
    }
}
