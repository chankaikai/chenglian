package com.chenglian.scm.excel;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** 手写取数的数据集（用户、日志、库存等不是单表实体的场景） */
class SimpleDataset implements ExportDataset {
    private final String key, title, group;
    private final String[] roles;
    private final List<String> headers;
    private final Function<Map<String, String>, List<List<Object>>> loader;

    SimpleDataset(String key, String title, String group, String[] roles, List<String> headers,
                  Function<Map<String, String>, List<List<Object>>> loader) {
        this.key = key;
        this.title = title;
        this.group = group;
        this.roles = roles;
        this.headers = headers;
        this.loader = loader;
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
    public Result load(Map<String, String> filters) {
        return new Result(headers, loader.apply(filters));
    }
}
