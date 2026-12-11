package com.chenglian.scm.sc;

import com.chenglian.scm.common.BizException;
import com.chenglian.scm.message.MessageService;
import com.chenglian.scm.security.CurrentUser;
import com.chenglian.scm.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.*;

/** 业务公共工具：当前用户身份、数据范围、通知、流程规则、参数解析、分页查询 */
@Component
@RequiredArgsConstructor
public class Biz {

    public final JdbcTemplate jdbc;
    private final MessageService messages;

    public static Timestamp now() {
        return Timestamp.valueOf(LocalDateTime.now());
    }

    public static String user() {
        return CurrentUser.get().getUsername();
    }

    public static boolean admin() {
        return CurrentUser.has("ADMIN");
    }

    /** 当前供应商账号所属的供应商 id；管理员返回 null（不限制）；未关联供应商的供应商账号直接拒绝 */
    public Long supplierScope() {
        LoginUser u = CurrentUser.get();
        if (u.getRoles().contains("ADMIN")) return null;
        List<Long> r = jdbc.queryForList("SELECT supplier_id FROM sys_user WHERE id=? AND supplier_id IS NOT NULL", Long.class, u.getUserId());
        if (r.isEmpty()) throw new BizException(403, "你的账号还没有关联供应商，请联系系统管理员在「供应商管理」里关联");
        return r.get(0);
    }

    /** 采购方数据范围：采购方只看自己的，管理员看全部；返回要匹配的用户名，null 表示不限制 */
    public String buyerScope() {
        return admin() ? null : user();
    }

    public String realName() {
        return CurrentUser.get().getRealName();
    }

    public List<String> supplierUsers(long supplierId) {
        return jdbc.queryForList("SELECT username FROM sys_user WHERE supplier_id=? AND status=1 AND deleted=0", String.class, supplierId);
    }

    public void notifyUser(String username, boolean warn, String title, String content, String type, Long id, String no) {
        messages.send(username, warn ? "WARN" : "INFO", title, content, type, id, no);
    }

    public void notifySupplier(long supplierId, boolean warn, String title, String content, String type, Long id, String no) {
        for (String u : supplierUsers(supplierId)) notifyUser(u, warn, title, content, type, id, no);
    }

    public void notifyRole(String role, boolean warn, String title, String content, String type, Long id, String no) {
        messages.sendToRole(role, Set.of(), warn ? "WARN" : "INFO", title, content, type, id, no);
    }

    /** 流程规则：没有配置（比如被清空过）时用默认值 */
    public Map<String, Object> rule(String bizType) {
        List<Map<String, Object>> r = jdbc.queryForList("SELECT need_approval, amount_threshold, approver_role, enabled FROM sc_flow_rule WHERE biz_type=? AND deleted=0", bizType);
        if (!r.isEmpty()) return r.get(0);
        Map<String, Object> d = new HashMap<>();
        d.put("need_approval", 0);
        d.put("amount_threshold", 0);
        d.put("approver_role", "ADMIN");
        d.put("enabled", 1);
        return d;
    }

    /** 这条业务是否要走审批：规则启用、需要审批，并且金额达到阈值 */
    public boolean needApproval(String bizType, BigDecimal amount) {
        Map<String, Object> r = rule(bizType);
        if (intOf(r.get("enabled")) == 0 || intOf(r.get("need_approval")) == 0) return false;
        BigDecimal th = new BigDecimal(String.valueOf(r.get("amount_threshold")));
        return amount == null || amount.compareTo(th) >= 0;
    }

    public String approverRole(String bizType) {
        return String.valueOf(rule(bizType).get("approver_role"));
    }

    private static int intOf(Object o) {
        return o == null ? 0 : ((Number) o).intValue();
    }

    /** 插入一行并返回自增 id（用 KeyHolder，不依赖同一个连接） */
    public long insert(String sql, Object... args) {
        org.springframework.jdbc.support.GeneratedKeyHolder kh = new org.springframework.jdbc.support.GeneratedKeyHolder();
        jdbc.update(con -> {
            java.sql.PreparedStatement ps = con.prepareStatement(sql, java.sql.Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
            return ps;
        }, kh);
        Number k = kh.getKey();
        return k == null ? 0 : k.longValue();
    }

    /** 查一行，不存在则报错 */
    public Map<String, Object> one(String sql, String notFound, Object... args) {
        List<Map<String, Object>> r = jdbc.queryForList(sql, args);
        if (r.isEmpty()) throw new BizException(notFound);
        return r.get(0);
    }

    public static String str(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (v == null) return null;
        String s = String.valueOf(v).strip();
        return s.isEmpty() ? null : s;
    }

    static final BigDecimal MAX_NUM = new BigDecimal("9999999999");

    /** 必填的正数：最多 4 位小数，不超过 99 亿，拒绝 0、负数、科学计数法写成的天文数字 */
    public static BigDecimal dec(Map<String, Object> m, String k, String label) {
        return num(m, k, label, false);
    }

    /** 必填的非负数（可以是 0，比如盘点实盘数量） */
    public static BigDecimal decZero(Map<String, Object> m, String k, String label) {
        return num(m, k, label, true);
    }

    private static BigDecimal num(Map<String, Object> m, String k, String label, boolean allowZero) {
        String s = str(m, k);
        if (s == null) throw new BizException("请填写" + label);
        BigDecimal d;
        try {
            d = new BigDecimal(s.replace(",", ""));
        } catch (NumberFormatException e) {
            throw new BizException(label + "必须是数字，当前填写的是「" + (s.length() > 20 ? s.substring(0, 20) + "…" : s) + "」");
        }
        if (d.signum() < 0) throw new BizException(label + "不能是负数");
        if (d.signum() == 0 && !allowZero) throw new BizException(label + "必须大于 0");
        if (d.compareTo(MAX_NUM) > 0) throw new BizException(label + "过大，请检查是否多输了几位（上限 99 亿）");
        if (d.stripTrailingZeros().scale() > 4) throw new BizException(label + "最多保留 4 位小数");
        return d;
    }

    public static java.sql.Date date(Map<String, Object> m, String k, String label) {
        String s = str(m, k);
        if (s == null) throw new BizException("请选择" + label);
        try {
            return java.sql.Date.valueOf(java.time.LocalDate.parse(s.length() > 10 ? s.substring(0, 10) : s));
        } catch (java.time.format.DateTimeParseException e) {
            throw new BizException(label + "格式不正确，应为 年-月-日");
        }
    }

    /** 未来日期：不能早于今天，也不能晚于三年后（防止把 2026 写成 2062 之类的笔误） */
    public static java.sql.Date dateAhead(Map<String, Object> m, String k, String label) {
        java.sql.Date d = date(m, k, label);
        java.time.LocalDate t = d.toLocalDate(), today = java.time.LocalDate.now();
        if (t.isBefore(today)) throw new BizException(label + "不能早于今天（" + today + "）");
        if (t.isAfter(today.plusYears(3))) throw new BizException(label + "超过三年后，请检查年份是否填错");
        return d;
    }

    /** 带长度限制的文本：超长直接提示，而不是等数据库报错 */
    public static String text(Map<String, Object> m, String k, String label, int max) {
        String s = str(m, k);
        if (s != null && s.length() > max) throw new BizException(label + "最多 " + max + " 个字，当前 " + s.length() + " 个");
        return s;
    }

    public static Long lng(Map<String, Object> m, String k, String label) {
        String s = str(m, k);
        if (s == null) throw new BizException("请选择" + label);
        try {
            double d = Double.parseDouble(s);
            if (d <= 0 || d != Math.rint(d) || d > 9e15) throw new NumberFormatException();
            return (long) d;
        } catch (NumberFormatException e) {
            throw new BizException(label + "不正确，请重新选择");
        }
    }

    /** 分页查询：select/from 里用 t 作主表别名；conds 为已带占位符的条件，列名必须是代码里写死的 */
    public Map<String, Object> page(String select, String from, List<String> conds, List<Object> args, String order, Map<String, String> q) {
        long current = Math.max(1, parse(q.get("current"), 1));
        long size = Math.min(200, Math.max(1, parse(q.get("size"), 10)));
        String where = conds.isEmpty() ? "1=1" : String.join(" AND ", conds);
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM " + from + " WHERE " + where, Long.class, args.toArray());
        List<Object> a2 = new ArrayList<>(args);
        a2.add((current - 1) * size);
        a2.add(size);
        List<Map<String, Object>> rows;
        String by = q.get("sortBy");
        if (by != null && by.matches("[a-z][A-Za-z0-9]{0,40}")) {
            // 用户点表头排序：列名只允许字母数字，转成 snake_case 后放进反引号；列名不存在或有歧义时退回默认排序，不让页面报错
            String col = by.replaceAll("([A-Z])", "_$1").toLowerCase();
            String dir = "desc".equalsIgnoreCase(q.get("sortDir")) ? "DESC" : "ASC";
            try {
                rows = jdbc.queryForList("SELECT " + select + " FROM " + from + " WHERE " + where + " ORDER BY `" + col + "` " + dir + ", " + order + " LIMIT ?,?", a2.toArray());
            } catch (org.springframework.dao.DataAccessException e) {
                rows = jdbc.queryForList("SELECT " + select + " FROM " + from + " WHERE " + where + " ORDER BY " + order + " LIMIT ?,?", a2.toArray());
            }
        } else {
            rows = jdbc.queryForList("SELECT " + select + " FROM " + from + " WHERE " + where + " ORDER BY " + order + " LIMIT ?,?", a2.toArray());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("records", TableCrud.camelRows(rows));
        out.put("total", total == null ? 0 : total);
        out.put("current", current);
        out.put("size", size);
        return out;
    }

    private static long parse(String s, long d) {
        try {
            return s == null ? d : Long.parseLong(s.strip());
        } catch (NumberFormatException e) {
            return d;
        }
    }

    /** 参数不空才加一个等值条件 */
    public static void eq(List<String> conds, List<Object> args, Map<String, String> q, String param, String col) {
        String v = q.get(param);
        if (v != null && !v.isBlank()) {
            conds.add(col + "=?");
            args.add(v.strip());
        }
    }

    public static void like(List<String> conds, List<Object> args, String kw, String... cols) {
        if (kw == null || kw.isBlank()) return;
        StringBuilder sb = new StringBuilder("(");
        for (int i = 0; i < cols.length; i++) {
            if (i > 0) sb.append(" OR ");
            sb.append(cols[i]).append(" LIKE ?");
            args.add("%" + kw.strip() + "%");
        }
        conds.add(sb.append(")").toString());
    }
}
