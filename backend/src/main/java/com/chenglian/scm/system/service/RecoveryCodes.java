package com.chenglian.scm.system.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/** 两步验证备用恢复码：一次性、只存哈希；手机丢失时可代替 6 位验证码登录。 */
@Service
@RequiredArgsConstructor
public class RecoveryCodes {
    public static final int COUNT = 8;
    private static final String ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";   // 去掉易混的 0/O/1/I
    private static final SecureRandom RNG = new SecureRandom();

    private final JdbcTemplate jdbc;

    public static boolean looksLike(String s) { return s != null && s.trim().matches("(?i)[A-Z0-9]{5}-?[A-Z0-9]{5}"); }

    private static String norm(String s) { return s.trim().replace("-", "").toUpperCase(); }

    private static String hash(String normalized) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(normalized.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }

    /** 作废旧码并生成一组新码，返回明文（仅此一次）。 */
    public List<String> regenerate(long userId) {
        jdbc.update("DELETE FROM sys_user_recovery WHERE user_id=?", userId);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < COUNT; i++) {
            StringBuilder sb = new StringBuilder();
            for (int j = 0; j < 10; j++) sb.append(ALPHABET.charAt(RNG.nextInt(ALPHABET.length())));
            jdbc.update("INSERT INTO sys_user_recovery(user_id, code_hash) VALUES(?,?)", userId, hash(sb.toString()));
            out.add(sb.substring(0, 5) + "-" + sb.substring(5));
        }
        return out;
    }

    /** 校验并消耗一个恢复码；成功返回 true。 */
    public boolean consume(long userId, String input) {
        if (!looksLike(input)) return false;
        return jdbc.update("UPDATE sys_user_recovery SET used_at=NOW() WHERE user_id=? AND code_hash=? AND used_at IS NULL", userId, hash(norm(input))) > 0;
    }

    public int remaining(long userId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM sys_user_recovery WHERE user_id=? AND used_at IS NULL", Integer.class, userId);
        return n == null ? 0 : n;
    }

    public void clear(long userId) { jdbc.update("DELETE FROM sys_user_recovery WHERE user_id=?", userId); }
}
