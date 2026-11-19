package com.chenglian.scm.system;

import com.chenglian.scm.system.service.RecoveryCodes;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 2FA 备用恢复码：格式、只存哈希、一次性消耗 */
class RecoveryCodesTest {

    private static String sha(String s) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void formatRecognition() {
        assertTrue(RecoveryCodes.looksLike("ABCDE-FGH23"));
        assertTrue(RecoveryCodes.looksLike("abcde-fgh23"));
        assertTrue(RecoveryCodes.looksLike("ABCDEFGH23"));
        assertFalse(RecoveryCodes.looksLike("123456"));          // 6 位 TOTP 不会被当成恢复码
        assertFalse(RecoveryCodes.looksLike("ABCD-EFGH23"));
        assertFalse(RecoveryCodes.looksLike(null));
    }

    @Test
    void regenerateReturnsEightDistinctCodesAndStoresOnlyHashes() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        RecoveryCodes rc = new RecoveryCodes(jdbc);
        List<String> codes = rc.regenerate(7L);
        assertEquals(RecoveryCodes.COUNT, codes.size());
        assertEquals(codes.size(), new HashSet<>(codes).size());
        codes.forEach(c -> assertTrue(c.matches("[2-9A-HJ-NP-Z]{5}-[2-9A-HJ-NP-Z]{5}"), c));
        verify(jdbc).update("DELETE FROM sys_user_recovery WHERE user_id=?", 7L);
        ArgumentCaptor<Object> hash = ArgumentCaptor.forClass(Object.class);
        verify(jdbc, times(RecoveryCodes.COUNT)).update(startsWith("INSERT INTO sys_user_recovery"), eq(7L), hash.capture());
        for (int i = 0; i < codes.size(); i++) {
            assertEquals(sha(codes.get(i).replace("-", "")), hash.getAllValues().get(i));
            assertFalse(hash.getAllValues().contains(codes.get(i)), "不能存明文");
        }
    }

    @Test
    void consumeIsOneShotAndNormalizesInput() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.update(contains("SET used_at"), eq(3L), eq(sha("ABCDEFGH23")))).thenReturn(1, 0);
        RecoveryCodes rc = new RecoveryCodes(jdbc);
        assertTrue(rc.consume(3L, " abcde-fgh23 "), "忽略大小写、连字符和空格");
        assertFalse(rc.consume(3L, "ABCDE-FGH23"), "第二次使用同一个码必须失败");
    }

    @Test
    void consumeRejectsNonCodesWithoutTouchingDatabase() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        RecoveryCodes rc = new RecoveryCodes(jdbc);
        assertFalse(rc.consume(3L, "123456"));
        assertFalse(rc.consume(3L, null));
        verifyNoInteractions(jdbc);
    }
}
