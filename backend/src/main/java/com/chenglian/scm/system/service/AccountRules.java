package com.chenglian.scm.system.service;

import com.chenglian.scm.common.BizException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Set;

/** 账号相关通用规则：登录凭据唯一性、格式校验、密码强度、2FA 角色范围。 */
@Component
public class AccountRules {

    /** 需要 2FA 的高权限角色：主管/经理/总监/负责人级别与管理员 */
    private static final Set<String> HIGH = Set.of("ADMIN");

    private final JdbcTemplate jdbc;

    public AccountRules(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public static boolean requires2fa(java.util.List<String> roles) {
        return roles.stream().anyMatch(r -> HIGH.contains(r) || r.endsWith("_MANAGER"));
    }

    /** 个人ID：英文字母、数字、下划线，4-32 位 */
    public static void checkUsername(String v) {
        if (v == null || !v.matches("[A-Za-z0-9_]{4,32}")) {
            throw new BizException("个人ID 只能由英文字母、数字和下划线组成，长度 4-32 位");
        }
    }

    public static void checkPhone(String v) {
        if (v != null && !v.isBlank() && !v.matches("1[3-9]\\d{9}")) throw new BizException("手机号格式不正确（11 位中国大陆手机号）");
    }

    public static void checkIdCard(String v) {
        if (v != null && !v.isBlank() && !v.matches("\\d{17}[0-9Xx]")) throw new BizException("身份证号格式不正确（18 位）");
    }

    public static void checkPassword(String pwd) {
        if (pwd == null || pwd.length() < 8 || pwd.length() > 64 || !pwd.matches(".*[A-Za-z].*") || !pwd.matches(".*\\d.*")) {
            throw new BizException("新密码至少 8 位，且同时包含字母和数字");
        }
    }

    public static String mask(String idCard) {
        if (idCard == null || idCard.length() < 10) return idCard;
        return idCard.substring(0, 3) + "***********" + idCard.substring(idCard.length() - 4);
    }

    /** 该值是否已被其他用户当作个人ID/工号/手机号/身份证号占用（这四项都能用于登录，必须互不冲突） */
    public boolean taken(String value, Long excludeUserId) {
        if (value == null || value.isBlank()) return false;
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM sys_user WHERE deleted=0 AND id<>? AND "
                + "(LOWER(username)=LOWER(?) OR emp_no=? OR phone=? OR UPPER(id_card)=UPPER(?))",
                Integer.class, excludeUserId == null ? -1L : excludeUserId, value, value, value, value);
        return n != null && n > 0;
    }

    /** 旧个人ID 在冻结期内不允许被别人注册，避免冒用 */
    public boolean frozen(String username, Long excludeUserId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM sys_username_history WHERE LOWER(old_name)=LOWER(?) AND frozen_until>NOW() AND user_id<>?",
                Integer.class, username, excludeUserId == null ? -1L : excludeUserId);
        return n != null && n > 0;
    }

    public void requireFree(String label, String value, Long excludeUserId) {
        if (value != null && !value.isBlank() && taken(value, excludeUserId)) {
            throw new BizException(label + "「" + value + "」已被其他账号使用");
        }
    }

    public static String newUsername() {
        StringBuilder sb = new StringBuilder("CL");
        java.security.SecureRandom r = new java.security.SecureRandom();
        for (int i = 0; i < 16; i++) sb.append("0123456789ABCDEF".charAt(r.nextInt(16)));
        return sb.toString();
    }
}
