package com.chenglian.scm.sc;

import com.chenglian.scm.common.BizException;
import com.chenglian.scm.common.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** 供应商：需求查看、报价反馈、订单接收、生产反馈（只能看到关联到自己账号的供应商数据） */
@RestController
@RequestMapping("/api/sc/supplier")
@RequiredArgsConstructor
public class SupplierController {

    private final Biz biz;
    private final OrderService orders;
    private final FulfillService fulfill;

    // ---------------- 需求与报价 ----------------

    /** 供应商能看到的需求：自己有供货关系的 SKU，且还在报价阶段，或者自己已经报过价 */
    @GetMapping("/demands")
    public Result<Map<String, Object>> demands(@RequestParam Map<String, String> q) {
        Long sid = biz.supplierScope();
        long s = sid == null ? 0 : sid;
        List<String> c = new ArrayList<>(List.of("t.deleted=0"));
        List<Object> a = new ArrayList<>();
        if (sid != null) {
            c.add("EXISTS (SELECT 1 FROM bd_sku_supplier ss WHERE ss.sku_id=t.sku_id AND ss.supplier_id=" + s + " AND ss.deleted=0)");
            c.add("(t.status IN ('PENDING_RESPONSE','QUOTED') OR EXISTS (SELECT 1 FROM sc_quote q0 WHERE q0.demand_id=t.id AND q0.supplier_id=" + s + " AND q0.status<>'WITHDRAWN'))");
        }
        Biz.eq(c, a, q, "status", "t.status");
        if ("1".equals(q.get("unquoted"))) c.add("NOT EXISTS (SELECT 1 FROM sc_quote q1 WHERE q1.demand_id=t.id AND q1.supplier_id=" + s + " AND q1.status<>'WITHDRAWN')");
        Biz.like(c, a, q.get("keyword"), "t.no", "p.name", "k.code", "k.spec");
        String sel = "t.id, t.no, t.qty, t.expect_date, t.status, t.remark, t.created_at, k.code sku_code, k.spec, k.unit, p.name spu_name, w.name warehouse_name, t.buyer_name, "
                + "(SELECT q.price FROM sc_quote q WHERE q.demand_id=t.id AND q.supplier_id=" + s + " AND q.status<>'WITHDRAWN') my_price, "
                + "(SELECT q.status FROM sc_quote q WHERE q.demand_id=t.id AND q.supplier_id=" + s + " AND q.status<>'WITHDRAWN') my_status";
        String from = "sc_demand t JOIN bd_sku k ON k.id=t.sku_id JOIN bd_spu p ON p.id=k.spu_id JOIN bd_warehouse w ON w.id=t.warehouse_id";
        return Result.ok(biz.page(sel, from, c, a, "t.id DESC", q));
    }

    /** 报价（已报价的可以修改，被选定后不能改） */
    @PostMapping("/demands/{id}/quote")
    @Transactional
    public Result<Void> quote(@PathVariable long id, @RequestBody Map<String, Object> body) {
        Long sid = biz.supplierScope();
        if (sid == null) throw new BizException("请使用供应商账号报价");
        Map<String, Object> d = biz.one("SELECT * FROM sc_demand WHERE id=? AND deleted=0", "需求不存在", id);
        Integer rel = biz.jdbc.queryForObject("SELECT COUNT(*) FROM bd_sku_supplier WHERE sku_id=? AND supplier_id=? AND deleted=0", Integer.class, d.get("sku_id"), sid);
        if (rel == null || rel == 0) throw new BizException(403, "该物料不在你的供货范围内");
        Map<String, Object> sup = biz.one("SELECT coop_status FROM bd_supplier WHERE id=? AND deleted=0", "供应商不存在", sid);
        if (!"ACTIVE".equals(sup.get("coop_status"))) throw new BizException("当前合作状态不是「合作中」，不能报价");
        if (!List.of("PENDING_RESPONSE", "QUOTED").contains(d.get("status"))) throw new BizException("该需求已不在报价阶段");
        BigDecimal price = Biz.dec(body, "price", "报价单价"), qty = Biz.dec(body, "qty", "可供数量");
        java.sql.Date earliest = Biz.date(body, "earliestDate", "最早交期");
        if (earliest.toLocalDate().isBefore(LocalDate.now())) throw new BizException("最早交期不能早于今天");
        List<Map<String, Object>> old = biz.jdbc.queryForList("SELECT id, status FROM sc_quote WHERE demand_id=? AND supplier_id=?", id, sid);
        if (old.isEmpty()) {
            biz.insert("INSERT INTO sc_quote (demand_id,supplier_id,price,qty,earliest_date,remark,status,created_by,created_at) VALUES (?,?,?,?,?,?,?,?,?)",
                    id, sid, price, qty, earliest, Biz.str(body, "remark"), "SUBMITTED", Biz.user(), Biz.now());
        } else {
            if ("SELECTED".equals(old.get(0).get("status"))) throw new BizException("报价已被采购方选定，不能再修改");
            biz.jdbc.update("UPDATE sc_quote SET price=?, qty=?, earliest_date=?, remark=?, status='SUBMITTED', updated_by=?, updated_at=?, deleted=0 WHERE id=?",
                    price, qty, earliest, Biz.str(body, "remark"), Biz.user(), Biz.now(), old.get(0).get("id"));
        }
        biz.jdbc.update("UPDATE sc_demand SET status='QUOTED', updated_at=? WHERE id=? AND status='PENDING_RESPONSE'", Biz.now(), id);
        biz.notifyUser((String) d.get("buyer"), false, "收到供应商报价：" + d.get("no"), "单价 " + price + " 元，可供 " + qty.stripTrailingZeros().toPlainString() + "，最早交期 " + earliest, "DEMAND", id, (String) d.get("no"));
        return Result.ok();
    }

    @GetMapping("/quotes")
    public Result<Map<String, Object>> myQuotes(@RequestParam Map<String, String> q) {
        Long sid = biz.supplierScope();
        List<String> c = new ArrayList<>(List.of("t.deleted=0"));
        List<Object> a = new ArrayList<>();
        if (sid != null) {
            c.add("t.supplier_id=?");
            a.add(sid);
        }
        Biz.eq(c, a, q, "status", "t.status");
        Biz.like(c, a, q.get("keyword"), "d.no", "p.name");
        String sel = "t.*, d.no demand_no, d.qty demand_qty, d.expect_date, d.status demand_status, p.name spu_name, k.spec, k.unit";
        String from = "sc_quote t JOIN sc_demand d ON d.id=t.demand_id JOIN bd_sku k ON k.id=d.sku_id JOIN bd_spu p ON p.id=k.spu_id";
        return Result.ok(biz.page(sel, from, c, a, "t.id DESC", q));
    }

    @PostMapping("/quotes/{id}/withdraw")
    @Transactional
    public Result<Void> withdrawQuote(@PathVariable long id) {
        Map<String, Object> qt = biz.one("SELECT * FROM sc_quote WHERE id=? AND deleted=0", "报价不存在", id);
        Long sid = biz.supplierScope();
        if (sid != null && sid.longValue() != ((Number) qt.get("supplier_id")).longValue()) throw new BizException(403, "只能操作自己的报价");
        if (!"SUBMITTED".equals(qt.get("status"))) throw new BizException("只有待采购方确认的报价才能撤回");
        biz.jdbc.update("UPDATE sc_quote SET status='WITHDRAWN', updated_at=? WHERE id=?", Biz.now(), id);
        Integer left = biz.jdbc.queryForObject("SELECT COUNT(*) FROM sc_quote WHERE demand_id=? AND status IN ('SUBMITTED','SELECTED')", Integer.class, qt.get("demand_id"));
        if (left != null && left == 0) biz.jdbc.update("UPDATE sc_demand SET status='PENDING_RESPONSE', updated_at=? WHERE id=? AND status='QUOTED'", Biz.now(), qt.get("demand_id"));
        return Result.ok();
    }

    // ---------------- 订单 ----------------

    @GetMapping("/orders")
    public Result<Map<String, Object>> orderList(@RequestParam Map<String, String> q) {
        Long sid = biz.supplierScope();
        List<String> c = new ArrayList<>(List.of("t.deleted=0", "t.status NOT IN ('PENDING_APPROVAL','APPROVAL_REJECTED')"));
        List<Object> a = new ArrayList<>();
        if (sid != null) {
            c.add("t.supplier_id=?");
            a.add(sid);
        }
        Biz.eq(c, a, q, "status", "t.status");
        Biz.like(c, a, q.get("keyword"), "t.no", "t.buyer_name");
        return Result.ok(biz.page(BuyerController.ORDER_SELECT, BuyerController.ORDER_FROM, c, a, "t.id DESC", q));
    }

    @PostMapping("/orders/{id}/confirm")
    public Result<Void> confirm(@PathVariable long id) {
        orders.confirm(id);
        return Result.ok();
    }

    @PostMapping("/orders/{id}/reject")
    public Result<Void> reject(@PathVariable long id, @RequestBody Map<String, Object> body) {
        orders.reject(id, Biz.str(body, "reason"));
        return Result.ok();
    }

    @PostMapping("/orders/{id}/feedback")
    public Result<Void> feedback(@PathVariable long id, @RequestBody Map<String, Object> body) {
        orders.feedback(id, body);
        return Result.ok();
    }

    // ---------------- 发货 ----------------

    @GetMapping("/shipments")
    public Result<Map<String, Object>> shipments(@RequestParam Map<String, String> q) {
        Long sid = biz.supplierScope();
        List<String> c = new ArrayList<>(List.of("t.deleted=0"));
        List<Object> a = new ArrayList<>();
        if (sid != null) {
            c.add("t.supplier_id=?");
            a.add(sid);
        }
        Biz.eq(c, a, q, "status", "t.status");
        Biz.like(c, a, q.get("keyword"), "t.no", "o.no", "t.tracking_no");
        return Result.ok(biz.page(WmsController.SHIP_SELECT, WmsController.SHIP_FROM, c, a, "t.id DESC", q));
    }

    /** 还有未发数量、可以提交发货申请的订单下拉 */
    @GetMapping("/shippable-orders")
    public Result<List<Map<String, Object>>> shippable() {
        Long sid = biz.supplierScope();
        String sql = "SELECT t.id value, CONCAT(t.no,'  ',p.name,IFNULL(CONCAT(' ',k.spec),''),'  未发 ',(i.qty-i.shipped_qty)+0,k.unit) label FROM sc_order t JOIN sc_order_item i ON i.order_id=t.id "
                + "JOIN bd_sku k ON k.id=i.sku_id JOIN bd_spu p ON p.id=k.spu_id WHERE t.deleted=0 AND t.status IN ('CONFIRMED','IN_PRODUCTION','PARTIAL_SHIPPED','SHIPPED','PARTIAL_RECEIVED') "
                + "AND i.qty>i.shipped_qty" + (sid == null ? "" : " AND t.supplier_id=?") + " ORDER BY t.id DESC";
        return Result.ok(sid == null ? biz.jdbc.queryForList(sql) : biz.jdbc.queryForList(sql, sid));
    }

    @PostMapping("/shipments")
    public Result<Map<String, Object>> createShipment(@RequestBody Map<String, Object> body) {
        long id = fulfill.createShipment(body);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        return Result.ok(out);
    }

    @PostMapping("/shipments/{id}/cancel")
    public Result<Void> cancelShipment(@PathVariable long id) {
        fulfill.cancelShipment(id);
        return Result.ok();
    }
}
