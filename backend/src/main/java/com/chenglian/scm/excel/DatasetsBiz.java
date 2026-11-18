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
        String[] admin = {"ADMIN"};
        String md = "主数据", tr = "业务单据";
        l.add(sql(jdbc, "suppliers", "供应商档案", md, admin, List.of("编码", "名称", "联系人", "电话", "邮箱", "合作状态", "地址", "税号"),
                "bd_supplier t", "t.deleted=0", "t.code,t.name,t.contact", null,
                "t.code, t.name, t.contact, t.phone, t.email, t.coop_status, t.address, t.tax_no"));
        l.add(sql(jdbc, "skus", "商品 SKU", md, admin, List.of("SKU 编码", "商品", "规格", "计量单位", "包装单位", "包装换算", "参考价", "状态"),
                "bd_sku t JOIN bd_spu p ON p.id=t.spu_id", "t.deleted=0", "t.code,p.name,t.spec", null,
                "t.code, p.name, t.spec, t.unit, t.pack_unit, t.pack_ratio, t.ref_price, t.status"));
        l.add(sql(jdbc, "warehouses", "仓库", md, admin, List.of("编码", "名称", "地址", "状态"),
                "bd_warehouse t", "t.deleted=0", "t.code,t.name", null, "t.code, t.name, t.address, t.status"));
        l.add(sql(jdbc, "demands", "采购需求", tr, admin, List.of("需求号", "物料", "规格", "数量", "期望交期", "状态", "采购方", "发布时间"),
                "sc_demand t JOIN bd_sku k ON k.id=t.sku_id JOIN bd_spu p ON p.id=k.spu_id", "t.deleted=0", "t.no,p.name", "t.created_at",
                "t.no, p.name, k.spec, t.qty, t.expect_date, t.status, t.buyer_name, t.created_at"));
        l.add(sql(jdbc, "orders", "采购订单", tr, admin, List.of("订单号", "供应商", "采购方", "金额", "交期", "状态", "下单时间"),
                "sc_order t JOIN bd_supplier s ON s.id=t.supplier_id", "t.deleted=0", "t.no,s.name", "t.created_at",
                "t.no, s.name, t.buyer_name, t.total_amount, t.delivery_date, t.status, t.created_at"));
        l.add(sql(jdbc, "shipments", "发货单", tr, admin, List.of("发货单号", "订单号", "供应商", "收货仓库", "发货数量", "物流方式", "供应商单号", "状态", "提交时间"),
                "sc_shipment t JOIN sc_order o ON o.id=t.order_id JOIN bd_supplier s ON s.id=t.supplier_id JOIN bd_warehouse w ON w.id=t.warehouse_id JOIN sc_shipment_item i ON i.shipment_id=t.id",
                "t.deleted=0", "t.no,o.no,s.name", "t.created_at", "t.no, o.no, s.name, w.name, i.qty, t.ship_method, t.tracking_no, t.status, t.created_at"));
        l.add(sql(jdbc, "stock", "库存（按批次）", tr, admin, List.of("仓库", "SKU", "物料", "规格", "批次", "数量", "更新时间"),
                "sc_stock t JOIN bd_warehouse w ON w.id=t.warehouse_id JOIN bd_sku k ON k.id=t.sku_id JOIN bd_spu p ON p.id=k.spu_id", "t.qty<>0", "w.name,k.code,p.name", null,
                "w.name, k.code, p.name, k.spec, t.batch_no, t.qty, t.updated_at"));
        l.add(sql(jdbc, "accepts", "验收单", tr, admin, List.of("验收单号", "订单号", "供应商", "实收", "合格", "不合格", "结论", "验收时间"),
                "sc_accept t JOIN sc_order o ON o.id=t.order_id JOIN bd_supplier s ON s.id=t.supplier_id", "t.deleted=0", "t.no,o.no,s.name", "t.created_at",
                "t.no, o.no, s.name, t.recv_qty, t.accept_qty, t.reject_qty, t.result, t.created_at"));
        l.add(sql(jdbc, "statements", "对账单", tr, admin, List.of("对账单号", "订单号", "供应商", "数量", "金额", "发票号", "状态", "生成时间"),
                "sc_statement t JOIN sc_order o ON o.id=t.order_id JOIN bd_supplier s ON s.id=t.supplier_id", "t.deleted=0", "t.no,o.no,s.name", "t.created_at",
                "t.no, o.no, s.name, t.qty, t.amount, t.invoice_no, t.status, t.created_at"));
    }
}
