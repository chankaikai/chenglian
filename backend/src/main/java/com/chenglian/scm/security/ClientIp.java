package com.chenglian.scm.security;

import jakarta.servlet.http.HttpServletRequest;

import java.net.InetAddress;
import java.util.regex.Pattern;

/**
 * 取访问者的真实 IP。系统在 nginx 后面，getRemoteAddr() 永远是 nginx 容器的内网地址，
 * 所以只有当直接连接方是内网/本机（即 nginx）时，才信任它带来的 X-Real-IP / X-Forwarded-For；
 * 外网直连后端 8080 端口的请求带这些头不会被采信，防止伪造 IP。
 */
public final class ClientIp {
    private ClientIp() {}

    private static final Pattern VALID = Pattern.compile("^[0-9a-fA-F:.]{3,45}$");

    public static String of(HttpServletRequest req) {
        String remote = req.getRemoteAddr();
        if (isPrivate(remote)) {
            String x = clean(req.getHeader("X-Real-IP"));
            if (x != null) return x;
            String f = req.getHeader("X-Forwarded-For");
            if (f != null && !f.isBlank()) {
                x = clean(f.split(",")[0]);
                if (x != null) return x;
            }
        }
        return remote;
    }

    private static String clean(String s) {
        if (s == null) return null;
        s = s.trim();
        return VALID.matcher(s).matches() ? s : null;
    }

    /** 内网 / 本机 / 链路本地地址 */
    public static boolean isPrivate(String ip) {
        if (ip == null || ip.isBlank()) return true;
        try {
            if (!VALID.matcher(ip).matches()) return false;
            InetAddress a = InetAddress.getByName(ip);   // 纯数字地址，不会触发 DNS
            if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress()) return true;
            byte[] b = a.getAddress();
            return b.length == 16 && (b[0] & 0xfe) == 0xfc;   // IPv6 唯一本地地址 fc00::/7
        } catch (Exception e) {
            return false;
        }
    }
}
