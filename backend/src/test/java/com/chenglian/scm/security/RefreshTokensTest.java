package com.chenglian.scm.security;

import com.chenglian.scm.cache.KvStore;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 7 天免登录刷新令牌：签发、校验、轮换（旧令牌立即作废、到期时间不顺延）、撤销 */
class RefreshTokensTest {

    private static RefreshTokens make() {
        StringRedisTemplate t = mock(StringRedisTemplate.class);
        when(t.opsForValue()).thenThrow(new RuntimeException("redis down"));   // 用 KvStore 的内存后备实现
        return new RefreshTokens(new KvStore(t));
    }

    @Test
    void issuedTokenVerifiesAndCarriesUserAndSessionVersion() {
        RefreshTokens r = make();
        String t = r.issue(5L, 9);
        RefreshTokens.Entry e = r.verify(t);
        assertNotNull(e);
        assertEquals(5L, e.userId());
        assertEquals(9, e.sessionVer());
        long days = (e.expiresAtMs() - System.currentTimeMillis()) / 86_400_000L;
        assertTrue(days >= 6 && days <= 7);
    }

    @Test
    void unknownOrMalformedTokensAreRejected() {
        RefreshTokens r = make();
        assertNull(r.verify(null));
        assertNull(r.verify(""));
        assertNull(r.verify("short"));
        assertNull(r.verify("x".repeat(43)));
        assertNull(r.verify("x".repeat(500)));
    }

    @Test
    void rotateInvalidatesOldTokenAndKeepsOriginalExpiry() {
        RefreshTokens r = make();
        String old = r.issue(5L, 9);
        RefreshTokens.Entry e = r.verify(old);
        String fresh = r.rotate(old, e);
        assertNotEquals(old, fresh);
        assertNull(r.verify(old), "旧令牌不能再用");
        RefreshTokens.Entry e2 = r.verify(fresh);
        assertNotNull(e2);
        assertEquals(e.expiresAtMs(), e2.expiresAtMs(), "总有效期不因刷新而顺延");
    }

    @Test
    void rotateOfExpiredEntryIssuesNothing() {
        RefreshTokens r = make();
        String old = r.issue(5L, 9);
        assertNull(r.rotate(old, new RefreshTokens.Entry(5L, 9, System.currentTimeMillis() - 1000)));
        assertNull(r.verify(old));
    }

    @Test
    void revokeKillsToken() {
        RefreshTokens r = make();
        String t = r.issue(5L, 9);
        r.revoke(t);
        assertNull(r.verify(t));
        assertDoesNotThrow(() -> r.revoke(null));
    }

    @Test
    void tokensAreUnique() {
        RefreshTokens r = make();
        assertNotEquals(r.issue(1L, 1), r.issue(1L, 1));
    }
}
