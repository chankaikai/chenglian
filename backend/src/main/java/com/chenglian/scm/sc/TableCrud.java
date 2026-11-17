package com.chenglian.scm.sc;

import com.chenglian.scm.common.BizException;
import com.chenglian.scm.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** 表驱动的增删改查：按 {@link Ent} 定义拼 SQL，只允许写入定义过的列，所有值走参数绑定。 */
@Service
@RequiredArgsConstructor
public class TableCrud {

    private final JdbcTemplate jdbc;

    public Map<String, Object> page(Ent e, Map<String, String> q) {
        long current = Math.max(1, num(q.get("current"), 1));
        long size = Math.min(500, Math.max(1, num(q.get("size"), 10)));
        List<String> conds = new ArrayList<>();
        List<Object> args = new ArrayList<>();
        conds.add("t.deleted=0");
        String kw = q.get("keyword");
        if (kw != null && !kw.isBlank() && !e.keywordCols.isEmpty()) {
            StringBuilder sb = new StringBuilder("(");
            for (int i = 0; i < e.keywordCols.size(); i++) {
                if (i > 0) sb.append(" OR ");
                sb.append(e.keywordCols.get(i)).append(" LIKE ?");
                args.add("%" + kw.strip() + "%");
            }
            conds.add(sb.append(")").toString());
        }
        for (String f : e.filterCols) {
            String v = q.get(camel(f)) != null ? q.get(camel(f)) : q.get(f);
            if (v != null && !v.isBlank()) {
                conds.add("t." + col(f) + "=?");
                args.add(v);
            }
        }
        String where = String.join(" AND ", conds);
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM " + e.from + " WHERE " + where, Long.class, args.toArray());
        List<Object> a2 = new ArrayList<>(args);
        a2.add((current - 1) * size);
        a2.add(size);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT " + e.select + " FROM " + e.from + " WHERE " + where + " ORDER BY " + e.order + " LIMIT ?,?", a2.toArray());
        rows = camelRows(rows);
        e.post.accept(rows);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("records", rows);
        out.put("total", total == null ? 0 : total);
        out.put("current", current);
        out.put("size", size);
        return out;
    }

    public Map<String, Object> get(Ent e, long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT " + e.select + " FROM " + e.from + " WHERE t.deleted=0 AND t.id=?", id);
        if (rows.isEmpty()) throw new BizException("记录不存在或已删除");
        rows = camelRows(rows);
        e.post.accept(rows);
        return rows.get(0);
    }

    public long create(Ent e, Map<String, Object> d) {
        if (!e.allowCreate) throw new BizException("该数据不能手工新增");
        e.check.accept(d, null);
        List<String> names = new ArrayList<>();
        List<Object> vals = new ArrayList<>();
        for (Ent.Col c : e.cols) {
            Object v = value(c, pick(d, c.name()));
            if (c.required() && v == null) throw new BizException("请填写" + c.label());
            if (v != null) {
                names.add(c.name());
                vals.add(v);
            }
        }
        names.add("created_by");
        vals.add(who());
        names.add("created_at");
        vals.add(Timestamp.valueOf(LocalDateTime.now()));
        StringBuilder ph = new StringBuilder();
        for (int i = 0; i < names.size(); i++) ph.append(i == 0 ? "?" : ",?");
        try {
            return insertRow("INSERT INTO " + e.table + " (" + String.join(",", names) + ") VALUES (" + ph + ")", vals.toArray());
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw new BizException("编码或名称已存在，请换一个");
        }
    }

    private long insertRow(String sql, Object[] args) {
        org.springframework.jdbc.support.GeneratedKeyHolder kh = new org.springframework.jdbc.support.GeneratedKeyHolder();
        jdbc.update(con -> {
            java.sql.PreparedStatement ps = con.prepareStatement(sql, java.sql.Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
            return ps;
        }, kh);
        Number k = kh.getKey();
        return k == null ? 0 : k.longValue();
    }

    public void update(Ent e, long id, Map<String, Object> d) {
        get(e, id);
        e.check.accept(d, id);
        List<String> sets = new ArrayList<>();
        List<Object> vals = new ArrayList<>();
        for (Ent.Col c : e.cols) {
            if (!d.containsKey(c.name()) && !d.containsKey(camel(c.name()))) continue;
            Object v = value(c, pick(d, c.name()));
            if (c.required() && v == null) throw new BizException("请填写" + c.label());
            sets.add(c.name() + "=?");
            vals.add(v);
        }
        if (sets.isEmpty()) return;
        sets.add("updated_by=?");
        vals.add(who());
        sets.add("updated_at=?");
        vals.add(Timestamp.valueOf(LocalDateTime.now()));
        vals.add(id);
        try {
            jdbc.update("UPDATE " + e.table + " SET " + String.join(",", sets) + " WHERE id=? AND deleted=0", vals.toArray());
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw new BizException("编码或名称已存在，请换一个");
        }
    }

    public void delete(Ent e, long id) {
        if (!e.allowDelete) throw new BizException("该数据不能删除，可改为停用");
        get(e, id);
        e.beforeDelete.accept(id);
        jdbc.update("UPDATE " + e.table + " SET deleted=1, updated_by=?, updated_at=? WHERE id=?", who(), Timestamp.valueOf(LocalDateTime.now()), id);
    }

    static Object pick(Map<String, Object> d, String snake) {
        return d.containsKey(snake) ? d.get(snake) : d.get(camel(snake));
    }

    /** created_at → createdAt */
    public static String camel(String s) {
        StringBuilder sb = new StringBuilder();
        boolean up = false;
        for (char ch : s.toCharArray()) {
            if (ch == '_') {
                up = true;
            } else {
                sb.append(up ? Character.toUpperCase(ch) : ch);
                up = false;
            }
        }
        return sb.toString();
    }

    public static List<Map<String, Object>> camelRows(List<Map<String, Object>> rows) {
        List<Map<String, Object>> out = new ArrayList<>(rows.size());
        for (Map<String, Object> r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            for (Map.Entry<String, Object> en : r.entrySet()) m.put(camel(en.getKey()), en.getValue());
            m.remove("deleted");
            out.add(m);
        }
        return out;
    }

    private static String who() {
        try {
            return CurrentUser.get().getUsername();
        } catch (RuntimeException ex) {
            return "system";
        }
    }

    private static String col(String c) {
        if (!c.matches("[a-z_]+")) throw new BizException("非法筛选条件");
        return c;
    }

    private static long num(String s, long dflt) {
        try {
            return s == null ? dflt : Long.parseLong(s.strip());
        } catch (NumberFormatException ex) {
            return dflt;
        }
    }

    /** 按列类型转换前端传来的值；空串当作 null */
    static Object value(Ent.Col c, Object raw) {
        if (raw == null) return null;
        String s = String.valueOf(raw).strip();
        if (s.isEmpty()) return null;
        try {
            switch (c.type()) {
                case 'N':
                    return new BigDecimal(s);
                case 'I':
                    return (int) Double.parseDouble(s);
                case 'D':
                    return java.sql.Date.valueOf(LocalDate.parse(s.length() > 10 ? s.substring(0, 10) : s));
                default:
                    if (s.length() > 2000) throw new BizException(c.label() + "过长");
                    return s;
            }
        } catch (NumberFormatException | java.time.format.DateTimeParseException ex) {
            throw new BizException(c.label() + "格式不正确");
        }
    }
}
