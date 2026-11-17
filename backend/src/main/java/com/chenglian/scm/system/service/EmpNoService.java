package com.chenglian.scm.system.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 工号自动生成：字母 + 入职年月日 + 4 位流水，例如 2026-11-11 入职的第 1 人是 A202611110001。
 * 当天某个字母的 9999 个号用完后换下一个字母；字母表去掉了容易和数字混淆的 I、L、O。
 */
@Component
public class EmpNoService {
    private static final String LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ";
    private final JdbcTemplate db;

    public EmpNoService(JdbcTemplate db) { this.db = db; }

    public String next() { return next(LocalDate.now()); }

    public synchronized String next(LocalDate day) {
        String d = day.format(DateTimeFormatter.BASIC_ISO_DATE);
        for (int i = 0; i < LETTERS.length(); i++) {
            String prefix = LETTERS.charAt(i) + d;
            String max = db.queryForObject("SELECT MAX(emp_no) FROM sys_user WHERE emp_no REGEXP ?", String.class, "^" + prefix + "[0-9]{4}$");
            int n = max == null ? 0 : Integer.parseInt(max.substring(prefix.length()));
            if (n < 9999) return prefix + String.format("%04d", n + 1);
        }
        throw new IllegalStateException("当天的工号已用完");
    }
}
