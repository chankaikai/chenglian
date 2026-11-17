package com.chenglian.scm.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;

@Component
public class JwtUtil {

    private final SecretKey key;
    private final long expireMillis;

    public JwtUtil(@Value("${scm.jwt.secret}") String secret,
                   @Value("${scm.jwt.expire-hours}") long expireHours) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expireMillis = expireHours * 3600_000L;
    }

    public String generate(LoginUser u, int sessionVer) {
        Date now = new Date();
        return Jwts.builder()
                .subject(u.getUsername())
                .claim("uid", u.getUserId())
                .claim("name", u.getRealName())
                .claim("roles", u.getRoles())
                .claim("sv", sessionVer)
                .issuedAt(now)
                .expiration(new Date(now.getTime() + expireMillis))
                .signWith(key)
                .compact();
    }

    /** 取 token 中的会话版本，解析失败返回 -1 */
    public int sessionVer(String token) {
        try {
            Claims c = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            Number n = c.get("sv", Number.class);
            return n == null ? 0 : n.intValue();
        } catch (JwtException | IllegalArgumentException e) {
            return -1;
        }
    }

    /** 解析失败返回 null */
    @SuppressWarnings("unchecked")
    public LoginUser parse(String token) {
        try {
            Claims c = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            Number uid = c.get("uid", Number.class);
            return new LoginUser(uid.longValue(), c.getSubject(),
                    c.get("name", String.class), (List<String>) c.get("roles", List.class));
        } catch (JwtException | IllegalArgumentException e) {
            return null;
        }
    }
}
