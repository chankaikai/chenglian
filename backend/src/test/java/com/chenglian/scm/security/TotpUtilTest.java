package com.chenglian.scm.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 两步验证（TOTP，RFC 6238） */
class TotpUtilTest {

    @Test
    void secretLooksLikeBase32() {
        String s = TotpUtil.newSecret();
        assertEquals(32, s.length());
        assertTrue(s.matches("[A-Z2-7]+"));
        assertNotEquals(s, TotpUtil.newSecret());
    }

    @Test
    void rfc6238Vector() {
        // RFC 6238 附录 B：密钥 ASCII "12345678901234567890" 的 Base32，时间 59 秒（step=1）期望 94287082 的后 6 位
        String secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";
        assertEquals("287082", TotpUtil.code(secret, 1));
        assertEquals("081804", TotpUtil.code(secret, 37037036L));
    }

    @Test
    void verifyAcceptsCurrentCodeAndRejectsWrong() {
        String secret = TotpUtil.newSecret();
        long step = System.currentTimeMillis() / 30000L;
        assertTrue(TotpUtil.verify(secret, TotpUtil.code(secret, step)));
        assertTrue(TotpUtil.verify(secret, TotpUtil.code(secret, step - 1)), "允许前一个时间窗");
        assertFalse(TotpUtil.verify(secret, TotpUtil.code(secret, step + 5)), "相差太远的验证码无效");
        assertFalse(TotpUtil.verify(secret, null));
        assertFalse(TotpUtil.verify(secret, "12ab56"));
        assertFalse(TotpUtil.verify(secret, "12345"));
    }

    @Test
    void uriContainsIssuerAndSecret() {
        String u = TotpUtil.uri("澄链", "admin", "ABC234");
        assertTrue(u.startsWith("otpauth://totp/"));
        assertTrue(u.contains("secret=ABC234"));
        assertTrue(u.contains("digits=6"));
    }
}
