package com.chenglian.scm.common;

import java.sql.Timestamp;
import java.time.LocalDateTime;

/** JdbcTemplate 查询 DATETIME 列时，驱动可能返回 LocalDateTime 也可能返回 Timestamp，统一转换，避免强转异常。 */
public final class Times {
    private Times() {}

    public static LocalDateTime ldt(Object o) {
        if (o == null) return null;
        if (o instanceof LocalDateTime t) return t;
        if (o instanceof Timestamp t) return t.toLocalDateTime();
        if (o instanceof java.util.Date d) return new Timestamp(d.getTime()).toLocalDateTime();
        throw new IllegalArgumentException("不是时间类型：" + o.getClass());
    }

    public static long millis(Object o) {
        LocalDateTime t = ldt(o);
        return t == null ? 0 : t.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
    }
}
