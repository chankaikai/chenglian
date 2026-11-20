package com.chenglian.scm.sc;

import com.chenglian.scm.common.BizException;
import com.chenglian.scm.common.Result;
import com.chenglian.scm.system.service.DocNoService;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.*;

/** 采购方：需求发布与管理、报价比价与选定、订单创建与管理（模块拦截 ModuleGuard 已限定为采购方和管理员） */
@RestController
@RequestMapping("/api/sc/buyer")
@RequiredArgsConstructor
public class BuyerController {

    private final Biz biz;
    private final OrderService orders;
    private final DocNoService docNos;

    private static final String DEMAND_SELECT = "t.*, k.code sku_code, k.spec, k.unit, p.name spu_name, w.name warehouse_name, "
            + "(SELECT COUNT(*) FROM sc_quote q WHERE q.demand_id=t.id AND q.status IN ('SUBMITTED','SELECTED') AND q.deleted=0) quote_count, "
            + "(SELECT MIN(q.price) FROM sc_quote q WHERE q.demand_id=t.id AND q.status IN ('SUBMITTED','SELECTED') AND q.deleted=0) min_price, "
            + "(SELECT o.no FROM sc_order o WHERE o.demand_id=t.id AND o.status<>'CANCELLED' AND o.status<>'SUPPLIER_REJECTED' AND o.deleted=0 ORDER BY o.id DESC LIMIT 1) order_no";
    private static final String DEMAND_FROM = "sc_demand t JOIN bd_sku k ON k.id=t.sku_id JOIN bd_spu p ON p.id=k.spu_id JOIN bd_warehouse w ON w.id=t.warehouse_id";

    // ---------------- 需求 ----------------

    @GetMapping("/demands")
    public Result<Map<String, Object>> demands(@RequestParam Map<String, String> q) {
        List<String> c = new ArrayList<>(List.of("t.deleted=0"));
        List<Object> a = new ArrayList<>();
        String me = biz.buyerScope();
        if (me != null) {
            c.add("t.buyer=?");
            a.add(me);
        }
        Biz.eq(c, a, q, "status", "t.status");
        Biz.like(c, a, q.get("keyword"), "t.no", "p.name", "k.code", "k.spec");
        return Result.ok(biz.page(DEMAND_SELECT, DEMAND_FROM, c, a, "t.id DESC", q));
    }

    @PostMapping("/demands")
    @Transactional
    public Result<Map<String, Object>> createDemand(@RequestBody Map<String, Object> body) {
        long skuId = Biz.lng(body, "skuId", "物料");
        Map<String, Object> sku = biz.one("SELECT k.code, k.status, p.name FROM bd_sku k JOIN bd_spu p ON p.id=k.spu_id WHERE k.id=? AND k.deleted=0", "物料不存在", skuId);
        if (!"ENABLED".equals(sku.get("status"))) throw new BizException("该物料已停用，不能发布需求");
        var qty = Biz.dec(body, "qty", "数量");
        java.sql.Date expect = Biz.dateAhead(body, "expectDate", "期望交期");
        long wh = Biz.lng(body, "warehouseId", "收货仓库");
        biz.one("SELECT id FROM bd_warehouse WHERE id=? AND deleted=0 AND status='ENABLED'", "收货仓库不存在或已停用", wh);
        String no = docNos.next("DM");
        long id = biz.insert("INSERT INTO sc_demand (no,sku_id,qty,expect_date,warehouse_id,remark,status,buyer,buyer_name,created_by,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                no, skuId, qty, expect, wh, Biz.text(body, "remark", "备注", 300), "PENDING_RESPONSE", Biz.user(), biz.realName(), Biz.user(), Biz.now());
        List<Long> sids = biz.jdbc.queryForList("SELECT DISTINCT ss.supplier_id FROM bd_sku_supplier ss JOIN bd_supplier s ON s.id=ss.supplier_id "
                + "WHERE ss.sku_id=? AND ss.deleted=0 AND s.deleted=0 AND s.coop_status='ACTIVE'", Long.class, skuId);
        if (sids.isEmpty()) throw new BizException("该物料还没有「合作中」的供应商，没有人能报价。请先到物料档案关联供应商，或联系管理员");
        for (Long sid : sids) {
            biz.notifySupplier(sid, false, "新的采购需求：" + no, sku.get("name") + " × " + qty.stripTrailingZeros().toPlainString() + "，期望交期 " + expect + "，请尽快报价", "DEMAND", id, no);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("no", no);
        out.put("notified", sids.size());
        return Result.ok(out);
    }

    private Map<String, Object> myDemand(long id) {
        Map<String, Object> d = biz.one("SELECT * FROM sc_demand WHERE id=? AND deleted=0", "需求不存在", id);
        String me = biz.buyerScope();
        if (me != null && !me.equals(d.get("buyer"))) throw new BizException(403, "只能操作自己的需求");
        return d;
    }

    /** 撤回：只有还没有供应商响应的需求才能撤回 */
    @PostMapping("/demands/{id}/withdraw")
    public Result<Void> withdraw(@PathVariable long id) {
        Map<String, Object> d = myDemand(id);
        if (!"PENDING_RESPONSE".equals(d.get("status"))) throw new BizException("已有供应商报价的需求不能撤回，可以直接忽略报价或等订单完成后关闭");
        biz.jdbc.update("UPDATE sc_demand SET status='WITHDRAWN', updated_at=? WHERE id=?", Biz.now(), id);
        return Result.ok();
    }

    /** 关闭：订单已验收或已结算的需求才能关闭 */
    @PostMapping("/demands/{id}/close")
    public Result<Void> close(@PathVariable long id) {
        Map<String, Object> d = myDemand(id);
        Integer done = biz.jdbc.queryForObject("SELECT COUNT(*) FROM sc_order WHERE demand_id=? AND status IN ('ACCEPTED','CLOSED') AND deleted=0", Integer.class, id);
        if (!"ORDERED".equals(d.get("status")) || done == null || done == 0) throw new BizException("只有订单已验收或已结算的需求才能关闭");
        biz.jdbc.update("UPDATE sc_demand SET status='CLOSED', updated_at=? WHERE id=?", Biz.now(), id);
        return Result.ok();
    }

    // ---------------- 报价 ----------------

    @GetMapping("/quotes")
    public Result<Map<String, Object>> quotes(@RequestParam Map<String, String> q) {
        List<String> c = new ArrayList<>(List.of("t.deleted=0", "t.status<>'WITHDRAWN'"));
        List<Object> a = new ArrayList<>();
        String me = biz.buyerScope();
        if (me != null) {
            c.add("d.buyer=?");
            a.add(me);
        }
        Biz.eq(c, a, q, "demandId", "t.demand_id");
        Biz.eq(c, a, q, "status", "t.status");
        Biz.like(c, a, q.get("keyword"), "d.no", "p.name", "s.name");
        String sel = "t.*, d.no demand_no, d.status demand_status, d.qty demand_qty, d.expect_date, p.name spu_name, k.spec, k.unit, s.name supplier_name, "
                + "t.price*LEAST(t.qty,d.qty) total_amount, "
                + "(SELECT COUNT(*) FROM sc_order o WHERE o.supplier_id=t.supplier_id AND o.buyer=d.buyer AND o.status IN ('RECEIVED','ACCEPTED','CLOSED') AND o.deleted=0) coop_orders, "
                + "(SELECT ROUND(SUM(a.accept_qty)*100/NULLIF(SUM(a.recv_qty),0),1) FROM sc_accept a WHERE a.supplier_id=t.supplier_id AND a.deleted=0) hist_accept_rate, "
                + "(SELECT ROUND(SUM(DATE(COALESCE(h.arrived_at,h.signed_at))<=o2.delivery_date)*100/NULLIF(COUNT(*),0),1) FROM sc_shipment h JOIN sc_order o2 ON o2.id=h.order_id WHERE h.supplier_id=t.supplier_id AND h.status='SIGNED' AND h.deleted=0) hist_ontime_rate";
        String from = "sc_quote t JOIN sc_demand d ON d.id=t.demand_id JOIN bd_sku k ON k.id=d.sku_id JOIN bd_spu p ON p.id=k.spu_id JOIN bd_supplier s ON s.id=t.supplier_id";
        return Result.ok(biz.page(sel, from, c, a, "t.demand_id DESC, t.price ASC", q));
    }

    /** 选定报价：需求进入「已选定报价」，随后可以生成订单；可以改选其他报价 */
    @PostMapping("/quotes/{id}/select")
    @Transactional
    public Result<Void> select(@PathVariable long id) {
        Map<String, Object> qt = biz.one("SELECT * FROM sc_quote WHERE id=? AND deleted=0", "报价不存在", id);
        Map<String, Object> d = myDemand(((Number) qt.get("demand_id")).longValue());
        if (!List.of("QUOTED", "CONFIRMED").contains(d.get("status"))) throw new BizException("该需求当前不能选定报价（可能已下单或已撤回）");
        if (!"SUBMITTED".equals(qt.get("status")) && !"SELECTED".equals(qt.get("status"))) throw new BizException("该报价当前不可选");
        biz.jdbc.update("UPDATE sc_quote SET status='SUBMITTED' WHERE demand_id=? AND status='SELECTED'", d.get("id"));
        biz.jdbc.update("UPDATE sc_quote SET status='SELECTED' WHERE id=?", id);
        biz.jdbc.update("UPDATE sc_demand SET status='CONFIRMED', selected_quote_id=?, updated_at=? WHERE id=?", id, Biz.now(), d.get("id"));
        return Result.ok();
    }

    // ---------------- 订单 ----------------

    @GetMapping("/orders")
    public Result<Map<String, Object>> orderList(@RequestParam Map<String, String> q) {
        List<String> c = new ArrayList<>(List.of("t.deleted=0"));
        List<Object> a = new ArrayList<>();
        String me = biz.buyerScope();
        if (me != null) {
            c.add("t.buyer=?");
            a.add(me);
        }
        Biz.eq(c, a, q, "status", "t.status");
        Biz.eq(c, a, q, "supplierId", "t.supplier_id");
        Biz.like(c, a, q.get("keyword"), "t.no", "s.name");
        return Result.ok(biz.page(ORDER_SELECT, ORDER_FROM, c, a, "t.id DESC", q));
    }

    static final String ORDER_SELECT = "t.*, s.name supplier_name, w.name warehouse_name, "
            + "(SELECT GROUP_CONCAT(CONCAT(p.name,IFNULL(CONCAT(' ',k.spec),''),' × ',i.qty+0,k.unit) SEPARATOR '；') FROM sc_order_item i JOIN bd_sku k ON k.id=i.sku_id JOIN bd_spu p ON p.id=k.spu_id WHERE i.order_id=t.id) items_text";
    static final String ORDER_FROM = "sc_order t JOIN bd_supplier s ON s.id=t.supplier_id JOIN bd_warehouse w ON w.id=t.warehouse_id";

    /** 可以生成订单的需求（已选定报价）下拉 */
    @GetMapping("/orderable-demands")
    public Result<List<Map<String, Object>>> orderable() {
        String me = biz.buyerScope();
        String sql = "SELECT t.id value, CONCAT(t.no,'  ',p.name,IFNULL(CONCAT(' ',k.spec),''),' × ',t.qty+0,k.unit) label FROM sc_demand t JOIN bd_sku k ON k.id=t.sku_id JOIN bd_spu p ON p.id=k.spu_id "
                + "WHERE t.deleted=0 AND t.status='CONFIRMED'" + (me == null ? "" : " AND t.buyer=?") + " ORDER BY t.id DESC";
        return Result.ok(me == null ? biz.jdbc.queryForList(sql) : biz.jdbc.queryForList(sql, me));
    }

    @PostMapping("/orders")
    public Result<Map<String, Object>> createOrder(@RequestBody Map<String, Object> body) {
        long id = orders.create(body);
        Map<String, Object> o = biz.one("SELECT no, status FROM sc_order WHERE id=?", "订单不存在", id);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("no", o.get("no"));
        out.put("status", o.get("status"));
        return Result.ok(out);
    }

    @PostMapping("/orders/{id}/cancel")
    public Result<Void> cancel(@PathVariable long id, @RequestBody(required = false) Map<String, Object> body) {
        orders.cancel(id, body == null ? null : Biz.text(body, "reason", "原因", 300));
        return Result.ok();
    }

    @PostMapping("/orders/{id}/resubmit")
    public Result<Void> resubmit(@PathVariable long id) {
        orders.resubmit(id);
        return Result.ok();
    }

    @PostMapping("/orders/{id}/reschedule")
    public Result<Void> reschedule(@PathVariable long id, @RequestBody Map<String, Object> body) {
        orders.reschedule(id, Biz.dateAhead(body, "deliveryDate", "新交期"));
        return Result.ok();
    }

    // ---------------- 物流追踪 ----------------

    @GetMapping("/shipments")
    public Result<Map<String, Object>> shipments(@RequestParam Map<String, String> q) {
        List<String> c = new ArrayList<>(List.of("t.deleted=0", "t.status NOT IN ('PENDING_REVIEW','REVIEW_REJECTED','CANCELLED')"));
        List<Object> a = new ArrayList<>();
        String me = biz.buyerScope();
        if (me != null) {
            c.add("t.buyer=?");
            a.add(me);
        }
        Biz.eq(c, a, q, "status", "t.status");
        Biz.like(c, a, q.get("keyword"), "t.no", "o.no", "s.name", "t.tracking_no", "l.no");
        return Result.ok(biz.page(WmsController.SHIP_SELECT, WmsController.SHIP_FROM, c, a, "t.id DESC", q));
    }
}
