package com.chenglian.scm.sc;

import com.chenglian.scm.common.Result;
import com.chenglian.scm.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/** 工作台业务指标（按角色）与管理员数据看板 */
@RestController
@RequestMapping("/api/sc")
@RequiredArgsConstructor
public class ReportController {

    private final Biz biz;

    private long n(String sql, Object... args) {
        Long v = biz.jdbc.queryForObject(sql, Long.class, args);
        return v == null ? 0 : v;
    }

    private static void add(List<Map<String, Object>> out, String label, long value, String to) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("label", label);
        m.put("value", value);
        m.put("to", to);
        out.add(m);
    }

    /** 当前账号各角色的待办数量；管理员不参与业务办理，只看全局概况 */
    @GetMapping("/common/summary")
    public Result<List<Map<String, Object>>> summary() {
        List<Map<String, Object>> out = new ArrayList<>();
        if (CurrentUser.has("ADMIN")) {
            add(out, "供应商", n("SELECT COUNT(*) FROM bd_supplier WHERE deleted=0"), "/admin/suppliers");
            add(out, "待审核资质", n("SELECT COUNT(*) FROM bd_supplier_qual WHERE deleted=0 AND status='PENDING'"), "/admin/quals");
            add(out, "订单总数", n("SELECT COUNT(*) FROM sc_order WHERE deleted=0"), "/buyer/orders");
            add(out, "未处理异常", n("SELECT COUNT(*) FROM sc_exception WHERE deleted=0 AND status='OPEN'"), "/wms/exceptions");
            return Result.ok(out);
        }
        if (CurrentUser.has("BUYER")) {
            String me = Biz.user();
            add(out, "进行中需求", n("SELECT COUNT(*) FROM sc_demand WHERE deleted=0 AND buyer=? AND status IN ('PENDING_RESPONSE','QUOTED','CONFIRMED')", me), "/buyer/demands");
            add(out, "待供应商接单", n("SELECT COUNT(*) FROM sc_order WHERE deleted=0 AND buyer=? AND status IN ('PENDING_APPROVAL','CREATED')", me), "/buyer/orders");
            add(out, "在途发货", n("SELECT COUNT(*) FROM sc_shipment WHERE deleted=0 AND buyer=? AND status IN ('REVIEWED','IN_TRANSIT','ARRIVED')", me), "/buyer/shipments");
            add(out, "待验收", n("SELECT COUNT(*) FROM sc_shipment t WHERE t.deleted=0 AND t.buyer=? AND t.status='SIGNED' AND NOT EXISTS (SELECT 1 FROM sc_accept a WHERE a.shipment_id=t.id AND a.deleted=0)", me), "/buyer/accepts");
            add(out, "待对账/结算", n("SELECT COUNT(*) FROM sc_statement WHERE deleted=0 AND buyer=? AND status IN ('PENDING_BUYER','DISPUTED','SUPPLIER_CONFIRMED')", me), "/buyer/statements");
            add(out, "退换货进行中", n("SELECT COUNT(*) FROM sc_return WHERE deleted=0 AND buyer=? AND status IN ('PENDING_APPROVAL','APPLIED','REISSUING','REFUNDING')", me), "/buyer/returns");
        }
        if (CurrentUser.has("SUPPLIER")) {
            Long sid = biz.supplierScope();
            long s = sid == null ? -1 : sid;
            add(out, "待我报价", n("SELECT COUNT(*) FROM sc_demand t WHERE t.deleted=0 AND t.status IN ('PENDING_RESPONSE','QUOTED') AND EXISTS (SELECT 1 FROM bd_sku_supplier ss WHERE ss.sku_id=t.sku_id AND ss.supplier_id=? AND ss.deleted=0) "
                    + "AND NOT EXISTS (SELECT 1 FROM sc_quote q WHERE q.demand_id=t.id AND q.supplier_id=? AND q.status<>'WITHDRAWN')", s, s), "/supplier/demands");
            add(out, "待接单", n("SELECT COUNT(*) FROM sc_order WHERE deleted=0 AND supplier_id=? AND status='CREATED'", s), "/supplier/orders");
            add(out, "待发货订单", n("SELECT COUNT(DISTINCT o.id) FROM sc_order o JOIN sc_order_item i ON i.order_id=o.id WHERE o.deleted=0 AND o.supplier_id=? AND o.status IN ('CONFIRMED','IN_PRODUCTION','PARTIAL_SHIPPED') AND i.shipped_qty<i.qty", s), "/supplier/shipments");
            add(out, "待确认对账单", n("SELECT COUNT(*) FROM sc_statement WHERE deleted=0 AND supplier_id=? AND status='PENDING_SUPPLIER'", s), "/supplier/statements");
            add(out, "待处理退换货", n("SELECT COUNT(*) FROM sc_return WHERE deleted=0 AND supplier_id=? AND status='APPLIED'", s), "/supplier/returns");
        }
        if (CurrentUser.has("WH_ADMIN")) {
            add(out, "待审核发货", n("SELECT COUNT(*) FROM sc_shipment WHERE deleted=0 AND status='PENDING_REVIEW'"), "/wms/shipments");
            add(out, "待发运", n("SELECT COUNT(*) FROM sc_shipment WHERE deleted=0 AND status='REVIEWED'"), "/wms/shipments");
            add(out, "在途", n("SELECT COUNT(*) FROM sc_shipment WHERE deleted=0 AND status IN ('IN_TRANSIT','ARRIVED')"), "/wms/shipments");
            add(out, "待退货出库", n("SELECT COUNT(*) FROM sc_return WHERE deleted=0 AND status IN ('REISSUING','REFUNDING') AND outbound_no IS NULL"), "/wms/returns");
            add(out, "库存低于下限", n("SELECT COUNT(*) FROM (SELECT t.warehouse_id FROM sc_stock t JOIN sc_stock_limit lm ON lm.warehouse_id=t.warehouse_id AND lm.sku_id=t.sku_id AND lm.deleted=0 "
                    + "GROUP BY t.warehouse_id, t.sku_id, lm.min_qty HAVING lm.min_qty IS NOT NULL AND SUM(t.qty)<lm.min_qty) x"), "/wms/stock");
            add(out, "未处理异常", n("SELECT COUNT(*) FROM sc_exception WHERE deleted=0 AND status='OPEN'"), "/wms/exceptions");
            add(out, "盘点中", n("SELECT COUNT(*) FROM sc_count WHERE deleted=0 AND status='COUNTING'"), "/wms/counts");
        }
        return Result.ok(out);
    }

    /** 管理员数据看板：近 6 个月订单、订单状态分布、供应商金额排名、各仓库库存量 */
    @GetMapping("/admin/report")
    public Result<Map<String, Object>> report() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("monthly", TableCrud.camelRows(biz.jdbc.queryForList("SELECT DATE_FORMAT(created_at,'%Y-%m') month, COUNT(*) cnt, COALESCE(SUM(total_amount),0) amount FROM sc_order WHERE deleted=0 "
                + "AND status NOT IN ('CANCELLED','APPROVAL_REJECTED') AND created_at>=DATE_SUB(DATE_FORMAT(NOW(),'%Y-%m-01'), INTERVAL 5 MONTH) GROUP BY month ORDER BY month")));
        out.put("byStatus", TableCrud.camelRows(biz.jdbc.queryForList("SELECT status, COUNT(*) cnt FROM sc_order WHERE deleted=0 GROUP BY status ORDER BY cnt DESC")));
        out.put("suppliers", TableCrud.camelRows(biz.jdbc.queryForList("SELECT s.name, COUNT(*) cnt, COALESCE(SUM(o.total_amount),0) amount FROM sc_order o JOIN bd_supplier s ON s.id=o.supplier_id "
                + "WHERE o.deleted=0 AND o.status NOT IN ('CANCELLED','APPROVAL_REJECTED','SUPPLIER_REJECTED') GROUP BY s.id, s.name ORDER BY amount DESC LIMIT 10")));
        out.put("stock", TableCrud.camelRows(biz.jdbc.queryForList("SELECT w.name, COALESCE(SUM(t.qty),0) qty, COUNT(DISTINCT t.sku_id) skus FROM bd_warehouse w LEFT JOIN sc_stock t ON t.warehouse_id=w.id WHERE w.deleted=0 GROUP BY w.id, w.name ORDER BY w.code")));
        return Result.ok(out);
    }
}
