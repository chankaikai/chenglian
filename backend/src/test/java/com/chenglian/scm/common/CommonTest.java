package com.chenglian.scm.common;

import org.junit.jupiter.api.Test;

import java.sql.Timestamp;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/** 公共工具：统一返回体、时间类型转换、业务异常 */
class CommonTest {

    @Test
    void resultOkAndFail() {
        Result<String> ok = Result.ok("x");
        assertEquals(200, ok.getCode());
        assertEquals("x", ok.getData());
        Result<Void> f = Result.fail(403, "无权限");
        assertEquals(403, f.getCode());
        assertEquals("无权限", f.getMessage());
        assertNull(Result.ok().getData());
    }

    @Test
    void timesConvertsAllDriverTypes() {
        LocalDateTime t = LocalDateTime.of(2026, 11, 15, 20, 30, 0);
        assertEquals(t, Times.ldt(t));
        assertEquals(t, Times.ldt(Timestamp.valueOf(t)));
        assertEquals(t, Times.ldt(new java.util.Date(Timestamp.valueOf(t).getTime())));
        assertNull(Times.ldt(null));
        assertEquals(0L, Times.millis(null));
        assertThrows(IllegalArgumentException.class, () -> Times.ldt("2026-11-15"));
    }

    @Test
    void bizExceptionCarriesMessage() {
        BizException e = new BizException("库存不足");
        assertEquals("库存不足", e.getMessage());
    }
}
