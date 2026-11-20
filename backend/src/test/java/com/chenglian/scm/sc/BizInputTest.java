package com.chenglian.scm.sc;

import com.chenglian.scm.common.BizException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 用户乱填数据时的输入校验：数量、日期、文本长度、ID */
class BizInputTest {

    private static String msg(Runnable r) {
        return assertThrows(BizException.class, r::run).getMessage();
    }

    @Test
    void quantityRules() {
        assertEquals(new BigDecimal("12.5"), Biz.dec(Map.of("q", "12.5"), "q", "数量"));
        assertEquals(new BigDecimal("1200"), Biz.dec(Map.of("q", "1,200"), "q", "数量"));
        assertTrue(msg(() -> Biz.dec(Map.of("q", "0"), "q", "数量")).contains("大于 0"));
        assertTrue(msg(() -> Biz.dec(Map.of("q", "-3"), "q", "数量")).contains("负数"));
        assertTrue(msg(() -> Biz.dec(Map.of("q", "abc"), "q", "数量")).contains("必须是数字"));
        assertTrue(msg(() -> Biz.dec(Map.of("q", "1e30"), "q", "数量")).contains("过大"));
        assertTrue(msg(() -> Biz.dec(Map.of("q", "1.123456"), "q", "数量")).contains("4 位小数"));
        assertTrue(msg(() -> Biz.dec(Map.of(), "q", "数量")).contains("请填写"));
    }

    @Test
    void zeroAllowedOnlyWhereMeaningful() {
        assertEquals(0, Biz.decZero(Map.of("q", "0"), "q", "实盘数量").signum());
        assertTrue(msg(() -> Biz.decZero(Map.of("q", "-1"), "q", "实盘数量")).contains("负数"));
    }

    @Test
    void futureDates() {
        LocalDate t = LocalDate.now();
        assertNotNull(Biz.dateAhead(Map.of("d", t.plusDays(5).toString()), "d", "交期"));
        assertTrue(msg(() -> Biz.dateAhead(Map.of("d", t.minusDays(1).toString()), "d", "交期")).contains("不能早于今天"));
        assertTrue(msg(() -> Biz.dateAhead(Map.of("d", t.plusYears(4).toString()), "d", "交期")).contains("三年"));
        assertTrue(msg(() -> Biz.dateAhead(Map.of("d", "2026-13-45"), "d", "交期")).contains("格式不正确"));
    }

    @Test
    void textLengthAndIds() {
        assertNull(Biz.text(Map.of("r", "   "), "r", "备注", 10));
        assertTrue(msg(() -> Biz.text(Map.of("r", "x".repeat(11)), "r", "备注", 10)).contains("最多 10"));
        assertEquals(7L, Biz.lng(Map.of("i", "7"), "i", "物料"));
        for (String bad : new String[]{"0", "-5", "1.5", "NaN", "1e30", "abc"})
            assertTrue(msg(() -> Biz.lng(Map.of("i", bad), "i", "物料")).contains("不正确"), bad);
    }
}
