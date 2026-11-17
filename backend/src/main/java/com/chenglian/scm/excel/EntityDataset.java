package com.chenglian.scm.excel;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chenglian.scm.security.CurrentUser;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** 按实体字段反射导出：字段中文名来自 Dict.TITLE，没有中文名的字段不导出 */
class EntityDataset<T> implements ExportDataset {
    private final String key, title, group;
    private final String[] roles;
    private final BaseMapper<T> mapper;
    private final Class<T> cls;
    private final List<String> keywordCols;
    private final String[] seeAllRoles;
    private final Set<String> exclude;
    private final boolean statusIsString;

    EntityDataset(String key, String title, String group, String[] roles, BaseMapper<T> mapper, Class<T> cls,
                  List<String> keywordCols, String[] seeAllRoles, boolean statusIsString, String... exclude) {
        this.key = key;
        this.title = title;
        this.group = group;
        this.roles = roles;
        this.mapper = mapper;
        this.cls = cls;
        this.keywordCols = keywordCols.stream().map(k -> k.replaceAll("([A-Z])", "_$1").toLowerCase()).toList();
        this.seeAllRoles = seeAllRoles;
        this.statusIsString = statusIsString;
        this.exclude = new HashSet<>(Arrays.asList(exclude));
    }

    @Override
    public String key() {
        return key;
    }

    @Override
    public String title() {
        return title;
    }

    @Override
    public String group() {
        return group;
    }

    @Override
    public String[] roles() {
        return roles;
    }

    @Override
    public Result load(Map<String, String> f) {
        QueryWrapper<T> w = new QueryWrapper<>();
        String kw = f.get("keyword");
        if (kw != null && !kw.isBlank() && !keywordCols.isEmpty()) {
            w.and(q -> {
                for (int i = 0; i < keywordCols.size(); i++) {
                    if (i > 0) {
                        q.or();
                    }
                    q.like(keywordCols.get(i), kw.trim());
                }
            });
        }
        String st = f.get("status");
        if (st != null && !st.isBlank()) {
            w.eq("status", statusIsString ? st : Integer.valueOf(st));
        }
        if (f.get("from") != null && !f.get("from").isBlank()) {
            w.ge("created_at", LocalDate.parse(f.get("from")).atStartOfDay());
        }
        if (f.get("to") != null && !f.get("to").isBlank()) {
            w.lt("created_at", LocalDate.parse(f.get("to")).plusDays(1).atStartOfDay());
        }
        if (seeAllRoles != null && !CurrentUser.has(seeAllRoles)) {
            w.eq("created_by", CurrentUser.get().getUsername());
        }
        w.orderByDesc("id").last("LIMIT " + ExcelKit.MAX_EXPORT_ROWS);
        List<T> list = mapper.selectList(w);

        List<Field> fields = columns();
        List<String> headers = new ArrayList<>();
        for (Field fd : fields) {
            headers.add(Dict.TITLE.get(fd.getName()));
        }
        List<List<Object>> rows = new ArrayList<>();
        for (T e : list) {
            List<Object> row = new ArrayList<>();
            for (Field fd : fields) {
                row.add(value(fd, e));
            }
            rows.add(row);
        }
        return new Result(headers, rows);
    }

    private List<Field> columns() {
        List<Field> all = new ArrayList<>();
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            List<Field> own = new ArrayList<>(Arrays.asList(c.getDeclaredFields()));
            // 父类字段（创建人、创建时间）放最后
            all.addAll(c == cls ? 0 : all.size(), own);
        }
        List<Field> out = new ArrayList<>();
        for (Field fd : all) {
            if (Modifier.isStatic(fd.getModifiers()) || exclude.contains(fd.getName())) {
                continue;
            }
            if (!Dict.TITLE.containsKey(fd.getName())) {
                continue;
            }
            Set<String> fr = Dict.FIELD_ROLES.get(fd.getName());
            if (fr != null && !CurrentUser.has(fr.toArray(new String[0]))) {
                continue;
            }
            fd.setAccessible(true);
            out.add(fd);
        }
        return out;
    }

    private Object value(Field fd, T e) {
        try {
            Object v = fd.get(e);
            if (v == null) {
                return null;
            }
            String n = fd.getName();
            if (Dict.YES_NO.contains(n)) {
                return (v instanceof Number x && x.intValue() == 1) || Boolean.TRUE.equals(v) ? "是" : "否";
            }
            if ("status".equals(n) && v instanceof Integer i) {
                return i == 1 ? "启用" : "停用";
            }
            if (v instanceof String s && Dict.CODE_FIELDS.contains(n)) {
                return Dict.CODE.getOrDefault(s, s);
            }
            if (v instanceof BigDecimal || v instanceof Number) {
                return v;
            }
            if (v instanceof LocalDateTime t) {
                String ts = t.toString().replace('T', ' ');
                return ts.length() > 19 ? ts.substring(0, 19) : ts;
            }
            return v;
        } catch (IllegalAccessException ex) {
            return null;
        }
    }
}
