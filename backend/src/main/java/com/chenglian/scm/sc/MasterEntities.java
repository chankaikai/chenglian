package com.chenglian.scm.sc;

import com.chenglian.scm.common.BizException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.*;

/** v1.1 主数据实体定义（表驱动 CRUD 使用） */
@Component
public class MasterEntities {

    private final Map<String, Ent> map = new LinkedHashMap<>();
    private final JdbcTemplate jdbc;

    public MasterEntities(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        add(supplier());
        add(qual());
        add(category());
        add(spu());
        add(sku());
        add(skuSupplier());
        add(warehouse());
        add(location());
        add(flowRule());
        add(notice());
        add(stockLimit());
    }

    public Ent get(String key) {
        Ent e = map.get(key);
        if (e == null) throw new BizException(404, "不存在的数据类型");
        return e;
    }

    private void add(Ent e) {
        map.put(e.key, e);
    }

    private void mustNot(String sql, Object arg, String msg) {
        Integer n = jdbc.queryForObject(sql, Integer.class, arg);
        if (n != null && n > 0) throw new BizException(msg);
    }

    private void oneOf(Object v, String label, String... allowed) {
        if (v == null || String.valueOf(v).isBlank()) return;
        if (!Arrays.asList(allowed).contains(String.valueOf(v).strip())) throw new BizException(label + "取值不正确");
    }

    private Ent supplier() {
        Ent e = new Ent("supplier", "bd_supplier");
        e.col("code", 'S', true, "供应商编码").col("name", 'S', true, "供应商名称").col("short_name", 'S', false, "简称")
                .col("contact", 'S', false, "联系人").col("phone", 'S', false, "电话").col("email", 'S', false, "邮箱")
                .col("address", 'S', false, "地址").col("tax_no", 'S', false, "税号").col("bank_name", 'S', false, "开户行")
                .col("bank_account", 'S', false, "银行账号").col("coop_status", 'S', false, "合作状态").col("remark", 'S', false, "备注");
        e.joined("t.*, (SELECT GROUP_CONCAT(u.id) FROM sys_user u WHERE u.supplier_id=t.id AND u.deleted=0) user_id_str, "
                        + "(SELECT COUNT(*) FROM bd_supplier_qual q WHERE q.supplier_id=t.id AND q.status='APPROVED' AND q.deleted=0) qual_ok, "
                        + "(SELECT COUNT(*) FROM bd_supplier_qual q WHERE q.supplier_id=t.id AND q.status='PENDING' AND q.deleted=0) qual_pending",
                "bd_supplier t");
        e.kw("t.code", "t.name", "t.short_name", "t.contact").filter("coop_status");
        e.check = (d, id) -> oneOf(TableCrud.pick(d, "coop_status"), "合作状态", "ACTIVE", "SUSPENDED", "TERMINATED");
        e.post = rows -> {
            for (Map<String, Object> r : rows) {
                List<Long> ids = new ArrayList<>();
                Object s = r.remove("userIdStr");
                if (s != null && !String.valueOf(s).isBlank()) {
                    for (String x : String.valueOf(s).split(",")) ids.add(Long.parseLong(x.strip()));
                }
                r.put("userIds", ids);
            }
        };
        e.beforeDelete = id -> mustNot("SELECT COUNT(*) FROM bd_sku_supplier WHERE supplier_id=? AND deleted=0", id, "该供应商已有供货关系，请改为「已终止」合作状态而不是删除");
        return e;
    }

    private Ent qual() {
        Ent e = new Ent("supplier-qual", "bd_supplier_qual");
        e.col("supplier_id", 'I', true, "供应商").col("qual_name", 'S', true, "资质名称").col("qual_no", 'S', false, "证书编号")
                .col("valid_to", 'D', false, "有效期至").col("remark", 'S', false, "备注");
        e.joined("t.*, s.name supplier_name", "bd_supplier_qual t JOIN bd_supplier s ON s.id=t.supplier_id");
        e.kw("t.qual_name", "t.qual_no", "s.name").filter("supplier_id", "status");
        return e;
    }

    private Ent category() {
        Ent e = new Ent("category", "bd_category");
        e.col("code", 'S', true, "分类编码").col("name", 'S', true, "分类名称").col("parent_id", 'I', false, "上级分类")
                .col("attr_template", 'S', false, "属性模板").col("sort_no", 'I', false, "排序");
        e.joined("t.*, p.name parent_name", "bd_category t LEFT JOIN bd_category p ON p.id=t.parent_id");
        e.kw("t.code", "t.name").order = "t.sort_no, t.id";
        e.check = (d, id) -> {
            Object pid = TableCrud.pick(d, "parent_id");
            if (id != null && pid != null && String.valueOf(pid).equals(String.valueOf(id))) throw new BizException("上级分类不能选自己");
        };
        e.beforeDelete = id -> {
            mustNot("SELECT COUNT(*) FROM bd_spu WHERE category_id=? AND deleted=0", id, "该分类下还有商品，不能删除");
            mustNot("SELECT COUNT(*) FROM bd_category WHERE parent_id=? AND deleted=0", id, "该分类下还有子分类，不能删除");
        };
        return e;
    }

    private Ent spu() {
        Ent e = new Ent("spu", "bd_spu");
        e.col("code", 'S', true, "SPU 编码").col("name", 'S', true, "商品名称").col("category_id", 'I', false, "分类").col("brand", 'S', false, "品牌")
                .col("base_unit", 'S', true, "基础计量单位").col("attrs", 'S', false, "属性").col("description", 'S', false, "描述").col("status", 'S', false, "业务状态");
        e.joined("t.*, c.name category_name, c.attr_template attr_template, (SELECT COUNT(*) FROM bd_sku k WHERE k.spu_id=t.id AND k.deleted=0) sku_count",
                "bd_spu t LEFT JOIN bd_category c ON c.id=t.category_id");
        e.kw("t.code", "t.name", "t.brand").filter("category_id", "status");
        e.check = (d, id) -> oneOf(TableCrud.pick(d, "status"), "业务状态", "ENABLED", "DISABLED", "PENDING", "OBSOLETE");
        e.beforeDelete = id -> mustNot("SELECT COUNT(*) FROM bd_sku WHERE spu_id=? AND deleted=0", id, "该商品下还有 SKU，请先删除 SKU，或改为「已淘汰」");
        return e;
    }

    private Ent sku() {
        Ent e = new Ent("sku", "bd_sku");
        e.col("code", 'S', true, "SKU 编码").col("spu_id", 'I', true, "所属商品").col("spec", 'S', false, "规格").col("unit", 'S', true, "计量单位")
                .col("pack_unit", 'S', false, "包装单位").col("pack_ratio", 'I', false, "包装换算").col("ref_price", 'N', false, "参考价").col("status", 'S', false, "业务状态");
        e.joined("t.*, p.code spu_code, p.name spu_name", "bd_sku t JOIN bd_spu p ON p.id=t.spu_id");
        e.kw("t.code", "t.spec", "p.name", "p.code").filter("spu_id", "status");
        e.check = (d, id) -> {
            oneOf(TableCrud.pick(d, "status"), "业务状态", "ENABLED", "DISABLED", "PENDING", "OBSOLETE");
            Object pu = TableCrud.pick(d, "pack_unit"), pr = TableCrud.pick(d, "pack_ratio");
            boolean hasU = pu != null && !String.valueOf(pu).isBlank(), hasR = pr != null && !String.valueOf(pr).isBlank();
            if (hasU != hasR) throw new BizException("包装单位和包装换算要一起填写，例如 1 箱 = 24 件");
            if (hasR && Double.parseDouble(String.valueOf(pr)) < 1) throw new BizException("包装换算必须大于等于 1");
        };
        e.beforeDelete = id -> mustNot("SELECT COUNT(*) FROM bd_sku_supplier WHERE sku_id=? AND deleted=0", id, "该 SKU 已有供货关系，请改为停用");
        return e;
    }

    private Ent skuSupplier() {
        Ent e = new Ent("sku-supplier", "bd_sku_supplier");
        e.col("sku_id", 'I', true, "SKU").col("supplier_id", 'I', true, "供应商").col("supplier_sku_code", 'S', false, "供应商商品编码")
                .col("moq", 'N', false, "最小起订量").col("lead_days", 'I', false, "供货周期（天）").col("price", 'N', false, "协议价");
        e.joined("t.*, k.code sku_code, k.spec sku_spec, p.name spu_name, s.name supplier_name",
                "bd_sku_supplier t JOIN bd_sku k ON k.id=t.sku_id JOIN bd_spu p ON p.id=k.spu_id JOIN bd_supplier s ON s.id=t.supplier_id");
        e.kw("k.code", "p.name", "s.name", "t.supplier_sku_code").filter("sku_id", "supplier_id");
        return e;
    }

    private Ent warehouse() {
        Ent e = new Ent("warehouse", "bd_warehouse");
        e.col("code", 'S', true, "仓库编码").col("name", 'S', true, "仓库名称").col("address", 'S', false, "地址").col("manager_id", 'I', false, "负责人")
                .col("status", 'S', false, "状态").col("remark", 'S', false, "备注");
        e.joined("t.*, u.real_name manager_name, (SELECT COUNT(*) FROM bd_location l WHERE l.warehouse_id=t.id AND l.deleted=0) location_count",
                "bd_warehouse t LEFT JOIN sys_user u ON u.id=t.manager_id");
        e.kw("t.code", "t.name", "t.address").filter("status");
        e.check = (d, id) -> oneOf(TableCrud.pick(d, "status"), "状态", "ENABLED", "DISABLED");
        e.beforeDelete = id -> mustNot("SELECT COUNT(*) FROM bd_location WHERE warehouse_id=? AND deleted=0", id, "该仓库下还有库位，请先删除库位或改为停用");
        return e;
    }

    private Ent location() {
        Ent e = new Ent("location", "bd_location");
        e.col("warehouse_id", 'I', true, "所属仓库").col("code", 'S', true, "库位编码").col("name", 'S', false, "库位名称").col("status", 'S', false, "状态");
        e.joined("t.*, w.name warehouse_name", "bd_location t JOIN bd_warehouse w ON w.id=t.warehouse_id");
        e.kw("t.code", "t.name", "w.name").filter("warehouse_id", "status");
        e.check = (d, id) -> oneOf(TableCrud.pick(d, "status"), "状态", "ENABLED", "DISABLED");
        return e;
    }

    private Ent flowRule() {
        Ent e = new Ent("flow-rule", "sc_flow_rule");
        e.col("need_approval", 'I', true, "是否审批").col("amount_threshold", 'N', true, "金额阈值").col("approver_role", 'S', true, "审批角色")
                .col("node_desc", 'S', false, "节点说明").col("enabled", 'I', true, "启用");
        e.kw("t.biz_type", "t.node_desc");
        e.order = "t.id";
        e.allowCreate = false;
        e.allowDelete = false;
        e.check = (d, id) -> oneOf(TableCrud.pick(d, "approver_role"), "审批角色", "ADMIN", "BUYER", "SUPPLIER", "WH_ADMIN");
        return e;
    }

    private Ent notice() {
        Ent e = new Ent("notice", "sys_notice");
        e.col("title", 'S', true, "标题").col("content", 'S', false, "内容").col("target_role", 'S', false, "发布对象")
                .col("pinned", 'I', false, "置顶").col("status", 'S', false, "状态");
        e.kw("t.title", "t.content").filter("status");
        e.order = "t.pinned DESC, t.id DESC";
        e.check = (d, id) -> {
            oneOf(TableCrud.pick(d, "target_role"), "发布对象", "ADMIN", "BUYER", "SUPPLIER", "WH_ADMIN");
            oneOf(TableCrud.pick(d, "status"), "状态", "PUBLISHED", "OFFLINE");
        };
        return e;
    }

    private Ent stockLimit() {
        Ent e = new Ent("stock-limit", "sc_stock_limit");
        e.col("warehouse_id", 'I', true, "仓库").col("sku_id", 'I', true, "物料").col("min_qty", 'N', false, "库存下限").col("max_qty", 'N', false, "库存上限");
        e.joined("t.*, w.name warehouse_name, k.code sku_code, p.name spu_name, k.spec",
                "sc_stock_limit t JOIN bd_warehouse w ON w.id=t.warehouse_id JOIN bd_sku k ON k.id=t.sku_id JOIN bd_spu p ON p.id=k.spu_id");
        e.kw("w.name", "k.code", "p.name").filter("warehouse_id", "sku_id");
        e.roles = new String[]{"ADMIN", "WH_ADMIN"};
        e.check = (d, id) -> {
            Object mn = TableCrud.pick(d, "min_qty"), mx = TableCrud.pick(d, "max_qty");
            if (mn == null || mx == null || String.valueOf(mn).isBlank() || String.valueOf(mx).isBlank()) return;
            if (Double.parseDouble(String.valueOf(mn)) > Double.parseDouble(String.valueOf(mx))) throw new BizException("库存下限不能大于上限");
        };
        return e;
    }
}
