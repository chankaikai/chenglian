package com.chenglian.scm.system;

import com.chenglian.scm.security.SecretsCheck;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;

/** 默认密钥检查：默认只告警，严格模式拒绝启动 */
class SecretsCheckTest {

    private static SecretsCheck make(String jwt, String admin, String db, String redis, boolean strict) {
        SecretsCheck c = new SecretsCheck();
        ReflectionTestUtils.setField(c, "jwt", jwt);
        ReflectionTestUtils.setField(c, "adminPwd", admin);
        ReflectionTestUtils.setField(c, "dbPwd", db);
        ReflectionTestUtils.setField(c, "redisPwd", redis);
        ReflectionTestUtils.setField(c, "strict", strict);
        return c;
    }

    @Test
    void defaultsOnlyWarnWhenNotStrict() {
        assertDoesNotThrow(() -> make("chenglian-scm-default-secret-key-x", "admin123", "chenglian123", "chenglian-redis", false).run(null));
    }

    @Test
    void strictModeRefusesToStartWithDefaults() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> make("chenglian-scm-default-secret-key-x", "Str0ng!pass", "x1y2z3w4", "r3d1s-pass", true).run(null));
        assertTrue(e.getMessage().contains("JWT_SECRET"));
        assertFalse(e.getMessage().contains("ADMIN_PASSWORD"));
    }

    @Test
    void strictModePassesWhenAllChanged() {
        assertDoesNotThrow(() -> make("a-long-random-jwt-secret-0123456789abcdef", "Str0ng!pass", "x1y2z3w4", "r3d1s-pass", true).run(null));
    }
}
