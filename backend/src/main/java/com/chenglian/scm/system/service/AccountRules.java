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

    private static final int[] IDW = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
    private static final char[] IDCHK = "10X98765432".toCharArray();

    /** 身份证号：18 位、出生日期真实存在且不在未来、末位校验码正确（拦住手滑输错一位） */
    public static void checkIdCard(String v) {
        if (v == null || v.isBlank()) return;
        if (!v.matches("\\d{17}[0-9Xx]")) throw new BizException("身份证号格式不正确（18 位，最后一位可以是 X）");
        try {
            java.time.LocalDate b = java.time.LocalDate.parse(v.substring(6, 14), java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
            if (b.isAfter(java.time.LocalDate.now()) || b.getYear() < 1900) throw new BizException("身份证号里的出生日期不合理，请核对");
        } catch (java.time.format.DateTimeParseException e) {
            throw new BizException("身份证号里的出生日期不存在，请核对");
        }
        int sum = 0;
        for (int i = 0; i < 17; i++) sum += (v.charAt(i) - '0') * IDW[i];
        if (Character.toUpperCase(v.charAt(17)) != IDCHK[sum % 11]) throw new BizException("身份证号校验码不对，请核对是否输错了某一位");
    }

    /** 姓名：2-20 个字，只能是汉字、字母、间隔号和空格，不能是纯数字或符号 */
    public static void checkRealName(String v) {
        if (v == null || v.isBlank()) throw new BizException("请填写姓名");
        String s = v.strip();
        if (s.length() < 2 || s.length() > 20) throw new BizException("姓名长度应为 2-20 个字");
        if (!s.matches("[\\u4e00-\\u9fa5A-Za-z·\\. ]+")) throw new BizException("姓名只能包含汉字、字母、间隔号和空格，不能有数字或其他符号");
    }

    public static void checkEmail(String v) {
        if (v == null || v.isBlank()) return;
        if (v.length() > 100 || !v.matches("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}")) throw new BizException("邮箱格式不正确，例如 name@example.com");
    }

    public static void checkPosition(String v) {
        if (v != null && v.strip().length() > 50) throw new BizException("职位最多 50 个字");
    }

    public static void checkPassword(String pwd) {
        if (pwd == null || pwd.length() < 8 || pwd.length() > 64 || !pwd.matches(".*[A-Za-z].*") || !pwd.matches(".*\\d.*")) {
            throw new BizException("密码至少 8 位（最多 64 位），且同时包含字母和数字");
        }
    }

    /** 密码不能和个人ID相同，也不能是 8 位以内的纯重复/连续字符 */
    public static void checkPassword(String pwd, String username) {
        checkPassword(pwd);
        if (username != null && pwd.equalsIgnoreCase(username)) throw new BizException("密码不能和个人ID相同");
        if (pwd.chars().distinct().count() <= 2) throw new BizException("密码过于简单，请不要使用重复的字符");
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
