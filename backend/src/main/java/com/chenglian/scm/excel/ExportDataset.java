package com.chenglian.scm.excel;

import java.util.List;
import java.util.Map;

/** 一个可导出的数据集：谁能导、导哪些列、按筛选条件取哪些行 */
public interface ExportDataset {
    String key();

    String title();

    /** 分组，用于数据中心页面 */
    String group();

    String[] roles();

    /** 返回 [表头, 行数据]，filters 含 keyword / status / from / to */
    Result load(Map<String, String> filters);

    record Result(List<String> headers, List<List<Object>> rows) {
    }
}
