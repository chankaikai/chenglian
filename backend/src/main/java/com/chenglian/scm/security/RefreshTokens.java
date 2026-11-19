package com.chenglian.scm.security;

import com.chenglian.scm.cache.KvStore;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;

/**
 * 「7 天内免登录」的刷新令牌：随机串，服务端只存哈希（Redis，带过期）。
 * 每次刷新都换新令牌（旧的立即作废），但总有效期从首次签发起算，最多 7 天；
 * 令牌绑定登录时的 session_ver，被踢下线、改密码、重置 2FA 后自动失效。
 */
@Component
public class RefreshTokens {
    public static final Duration LIFETIME = Duration.ofDays(7);
    private static final SecureRandom RNG = new SecureRandom();

    public record Entry(long userId, int sessionVer, long expiresAtMs) {}

    private final KvStore kv;

    public RefreshTokens(KvStore kv) { this.kv = kv; }

    private static String key(String token) {
        try {
            return "refresh:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    private static String random() {
        byte[] b = new byte[32];
        RNG.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    /** 新登录时签发，有效期 7 天。 */
    public String issue(long userId, int sessionVer) {
        return store(userId, sessionVer, System.currentTimeMillis() + LIFETIME.toMillis());
    }

    private String store(long userId, int sv, long expMs) {
        long left = expMs - System.currentTimeMillis();
        if (left <= 0) return null;
        String t = random();
        kv.set(key(t), userId + "|" + sv + "|" + expMs, Duration.ofMillis(left));
        return t;
    }

    /** 查询令牌；不存在、格式不对或已过期返回 null。 */
    public Entry verify(String token) {
        if (token == null || token.length() < 20 || token.length() > 100) return null;
        String v = kv.get(key(token));
        if (v == null) return null;
        try {
            String[] a = v.split("\\|");
            Entry e = new Entry(Long.parseLong(a[0]), Integer.parseInt(a[1]), Long.parseLong(a[2]));
            return e.expiresAtMs() > System.currentTimeMillis() ? e : null;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** 作废旧令牌并换发新令牌，沿用原来的到期时间。 */
    public String rotate(String oldToken, Entry e) {
        kv.del(key(oldToken));
        return store(e.userId(), e.sessionVer(), e.expiresAtMs());
    }

    public void revoke(String token) {
        if (token != null && !token.isBlank()) kv.del(key(token));
    }
}
