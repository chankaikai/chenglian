package com.chenglian.scm.excel;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

/** 业务数据集注册处：每个业务模块上线时在这里登记它的导出项（直接用 SQL 取数，列头即导出表头）。 */
final class DatasetsBiz {
    private DatasetsBiz() {
    }

    /** 一个表一个导出项：sql 里可用 :kw（关键字，已加 %）、:from、:to 三个条件占位，由 build 统一替换 */
    static ExportDataset sql(JdbcTemplate jdbc, String key, String title, String group, String[] roles, List<String> headers,
                             String table, String where, String kwCols, String dateCol, String select) {
        return new SimpleDataset(key, title, group, roles, headers, f -> {
            StringBuilder sb = new StringBuilder("SELECT " + select + " FROM " + table + " WHERE " + where);
            java.util.ArrayList<Object> args = new java.util.ArrayList<>();
            String kw = f.get("keyword");
            if (kw != null && !kw.isBlank() && kwCols != null && !kwCols.isBlank()) {
                String[] cols = kwCols.split(",");
                sb.append(" AND (");
                for (int i = 0; i < cols.length; i++) {
                    sb.append(i == 0 ? "" : " OR ").append(cols[i]).append(" LIKE ?");
                    args.add("%" + kw.trim() + "%");
                }
                sb.append(")");
            }
            if (dateCol != null) {
                if (f.get("from") != null && !f.get("from").isBlank()) {
                    sb.append(" AND ").append(dateCol).append(" >= ?");
                    args.add(f.get("from"));
                }
                if (f.get("to") != null && !f.get("to").isBlank()) {
                    sb.append(" AND ").append(dateCol).append(" < DATE_ADD(?, INTERVAL 1 DAY)");
                    args.add(f.get("to"));
                }
            }
            sb.append(" ORDER BY 1 DESC LIMIT ").append(ExcelKit.MAX_EXPORT_ROWS);
            List<Map<String, Object>> rows = jdbc.queryForList(sb.toString(), args.toArray());
            List<List<Object>> out = new java.util.ArrayList<>();
            for (Map<String, Object> r : rows) {
                List<Object> line = new java.util.ArrayList<>();
                for (Object v : r.values()) line.add(v == null ? "" : (v instanceof java.sql.Timestamp t ? t.toString().substring(0, 19) : v));
                out.add(line);
            }
            return out;
        });
    }

    static void register(List<ExportDataset> l, JdbcTemplate jdbc) {
        // 业务数据集将在各业务模块版本中登记
    }
}
