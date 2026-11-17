package com.chenglian.scm.security;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 登录令牌：签发、解析、篡改与过期 */
class JwtUtilTest {

    private static final String SECRET = "unit-test-secret-unit-test-secret-unit-test-secret-0123456789";
    private final JwtUtil jwt = new JwtUtil(SECRET, 8);
    private final LoginUser user = new LoginUser(7L, "zhangsan", "张三", List.of("BUYER", "WH_ADMIN"));

    @Test
    void roundTrip() {
        String t = jwt.generate(user, 3);
        LoginUser u = jwt.parse(t);
        assertNotNull(u);
        assertEquals(7L, u.getUserId());
        assertEquals("zhangsan", u.getUsername());
        assertEquals("张三", u.getRealName());
        assertEquals(List.of("BUYER", "WH_ADMIN"), u.getRoles());
        assertEquals(3, jwt.sessionVer(t));
    }

    @Test
    void tamperedTokenRejected() {
        String t = jwt.generate(user, 1);
        String bad = t.substring(0, t.length() - 2) + (t.endsWith("AA") ? "BB" : "AA");
        assertNull(jwt.parse(bad));
        assertEquals(-1, jwt.sessionVer(bad));
        assertNull(jwt.parse("not-a-token"));
    }

    @Test
    void tokenFromOtherSecretRejected() {
        JwtUtil other = new JwtUtil("another-secret-another-secret-another-secret-another-secret-99", 8);
        assertNull(jwt.parse(other.generate(user, 1)));
    }

    @Test
    void expiredTokenRejected() {
        JwtUtil expired = new JwtUtil(SECRET, -1);
        assertNull(expired.parse(expired.generate(user, 1)));
    }
}
