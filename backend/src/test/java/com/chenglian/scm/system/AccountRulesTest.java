package com.chenglian.scm.system;

import com.chenglian.scm.common.BizException;
import com.chenglian.scm.system.service.AccountRules;
import com.chenglian.scm.system.service.PersonGen;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 账号字段校验与生成规则 */
class AccountRulesTest {

    @Test
    void usernameRules() {
        assertDoesNotThrow(() -> AccountRules.checkUsername("abc_123"));
        assertThrows(BizException.class, () -> AccountRules.checkUsername("ab"));
        assertThrows(BizException.class, () -> AccountRules.checkUsername("has space"));
        assertThrows(BizException.class, () -> AccountRules.checkUsername("中文名字啊"));
        assertThrows(BizException.class, () -> AccountRules.checkUsername(null));
        assertThrows(BizException.class, () -> AccountRules.checkUsername("a".repeat(33)));
    }

    @Test
    void phoneRules() {
        assertDoesNotThrow(() -> AccountRules.checkPhone("13800001111"));
        assertDoesNotThrow(() -> AccountRules.checkPhone(null));
        assertDoesNotThrow(() -> AccountRules.checkPhone(" "));
        assertThrows(BizException.class, () -> AccountRules.checkPhone("12800001111"));
        assertThrows(BizException.class, () -> AccountRules.checkPhone("1380000111"));
        assertThrows(BizException.class, () -> AccountRules.checkPhone("138000011112"));
    }

    @Test
    void idCardRules() {
        assertDoesNotThrow(() -> AccountRules.checkIdCard("11010119900101123X"));
        assertDoesNotThrow(() -> AccountRules.checkIdCard("11010119900101123x"));
        assertDoesNotThrow(() -> AccountRules.checkIdCard(null));
        assertThrows(BizException.class, () -> AccountRules.checkIdCard("1101011990010112"));
        assertThrows(BizException.class, () -> AccountRules.checkIdCard("11010119900101123Y"));
    }

    @Test
    void passwordRules() {
        assertDoesNotThrow(() -> AccountRules.checkPassword("abcd1234"));
        assertThrows(BizException.class, () -> AccountRules.checkPassword("abc1234"));      // 太短
        assertThrows(BizException.class, () -> AccountRules.checkPassword("abcdefgh"));     // 无数字
        assertThrows(BizException.class, () -> AccountRules.checkPassword("12345678"));     // 无字母
        assertThrows(BizException.class, () -> AccountRules.checkPassword(null));
    }

    @Test
    void maskKeepsHeadAndTail() {
        assertEquals("110***********123X", AccountRules.mask("11010119900101123X"));
        assertEquals("short", AccountRules.mask("short"));
        assertNull(AccountRules.mask(null));
    }

    @Test
    void twoFaRequiredForAdminAndManagers() {
        assertTrue(AccountRules.requires2fa(List.of("ADMIN")));
        assertTrue(AccountRules.requires2fa(List.of("BUYER", "SALES_MANAGER")));
        assertFalse(AccountRules.requires2fa(List.of("BUYER", "SUPPLIER", "WH_ADMIN")));
    }

    @Test
    void autoUsernameFormat() {
        String u = AccountRules.newUsername();
        assertTrue(u.matches("CL[0-9A-F]{16}"));
        assertDoesNotThrow(() -> AccountRules.checkUsername(u));
        assertNotEquals(u, AccountRules.newUsername());
    }

    @Test
    void generatedPersonDataPassesOwnValidators() {
        for (int i = 0; i < 50; i++) {
            String g = PersonGen.gender();
            String id = PersonGen.idCard(g, new HashSet<>());
            String ph = PersonGen.phone(new HashSet<>());
            assertDoesNotThrow(() -> AccountRules.checkIdCard(id));
            assertDoesNotThrow(() -> AccountRules.checkPhone(ph));
            // 倒数第二位：奇数为男、偶数为女
            int sexDigit = id.charAt(16) - '0';
            assertEquals("M".equals(g), sexDigit % 2 == 1);
        }
    }
}
