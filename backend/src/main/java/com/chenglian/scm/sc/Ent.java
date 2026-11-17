package com.chenglian.scm.sc;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 表驱动 CRUD 的一个实体定义：表、列表查询、可编辑列、校验钩子。
 * 列类型：S=字符串，N=小数，I=整数，D=日期。
 */
public class Ent {
    public record Col(String name, char type, boolean required, String label) {
    }

    public final String key;
    public final String table;
    public String select = "t.*";
    public String from;
    public String order = "t.id DESC";
    public final List<String> keywordCols = new ArrayList<>();
    /** 可作为等值筛选条件的列（前端传同名参数） */
    public final Set<String> filterCols = new LinkedHashSet<>();
    public final List<Col> cols = new ArrayList<>();
    /** 保存前校验：参数为（提交的数据，已存在记录的 id；新增时为 null） */
    public BiConsumer<Map<String, Object>, Long> check = (d, id) -> {
    };
    /** 列表查出来后补充字段 */
    public Consumer<List<Map<String, Object>>> post = rows -> {
    };
    /** 删除前校验 */
    public Consumer<Long> beforeDelete = id -> {
    };
    public boolean allowCreate = true;
    public boolean allowDelete = true;
    public String[] roles = {"ADMIN"};

    public Ent(String key, String table) {
        this.key = key;
        this.table = table;
        this.from = table + " t";
    }

    public Ent col(String name, char type, boolean required, String label) {
        cols.add(new Col(name, type, required, label));
        return this;
    }

    public Ent kw(String... c) {
        keywordCols.addAll(Arrays.asList(c));
        return this;
    }

    public Ent filter(String... c) {
        filterCols.addAll(Arrays.asList(c));
        return this;
    }

    public Ent joined(String select, String from) {
        this.select = select;
        this.from = from;
        return this;
    }
}
