package com.chenglian.scm.sc;

import com.chenglian.scm.common.BizException;
import com.chenglian.scm.common.Result;
import com.chenglian.scm.system.service.DocNoService;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** 验收、退换货、对账结算、质检报告、供应商绩效、历史查询。路径前缀决定角色（ModuleGuard）。 */
@RestController
@RequestMapping("/api/sc")
@RequiredArgsConstructor
public class SettleController {

    private final Biz biz;
    private final SettleService settle;
    private final ReturnService returns;
    private final DocNoService docNos;

    private static Map<String, Object> idNo(long id, String no) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("no", no);
        return m;
    }

    // ================= 采购方：验收 =================

    @GetMapping("/buyer/acceptable-shipments")
    public Result<List<Map<String, Object>>> acceptable() {
        String me = biz.buyerScope();
        return Result.ok(biz.jdbc.queryForList("SELECT t.id value, CONCAT(t.no,' / ',p.name,IFNULL(CONCAT(' ',k.spec),''),' 实收 ',i.received_qty+0,k.unit) label FROM sc_shipment t "
                + "JOIN sc_shipment_item i ON i.shipment_id=t.id JOIN bd_sku k ON k.id=i.sku_id JOIN bd_spu p ON p.id=k.spu_id "
                + "WHERE t.deleted=0 AND t.status='SIGNED' AND i.received_qty>0 AND (? IS NULL OR t.buyer=?) AND NOT EXISTS (SELECT 1 FROM sc_accept a WHERE a.shipment_id=t.id AND a.deleted=0) ORDER BY t.id DESC",
                me, me));
    }

    static final String ACC_SEL = "t.*, sh.no shipment_no, o.no order_no, s.name supplier_name, p.name spu_name, k.spec, k.unit";
    static final String ACC_FROM = "sc_accept t JOIN sc_shipment sh ON sh.id=t.shipment_id JOIN sc_order o ON o.id=t.order_id JOIN bd_supplier s ON s.id=t.supplier_id JOIN bd_sku k ON k.id=t.sku_id JOIN bd_spu p ON p.id=k.spu_id";

    private Result<Map<String, Object>> accepts(Map<String, String> q, boolean buyerSide) {
        List<String> c = new ArrayList<>(List.of("t.deleted=0"));
        List<Object> a = new ArrayList<>();
        scope(c, a, buyerSide, "t.buyer", "t.supplier_id");
        Biz.eq(c, a, q, "result", "t.result");
        Biz.like(c, a, q.get("keyword"), "t.no", "sh.no", "o.no", "p.name", "s.name");
        return Result.ok(biz.page(ACC_SEL, ACC_FROM, c, a, "t.id DESC", q));
    }

    /** 数据范围：管理员不限；采购方按账号；供应商按所属供应商 */
    private void scope(List<String> c, List<Object> a, boolean buyerSide, String buyerCol, String supplierCol) {
        if (buyerSide) {
            String me = biz.buyerScope();
            if (me != null) {
                c.add(buyerCol + "=?");
                a.add(me);
            }
        } else {
            Long sid = biz.supplierScope();
            if (sid != null) {
                c.add(supplierCol + "=?");
                a.add(sid);
            }
        }
    }

    @GetMapping("/buyer/accepts")
    public Result<Map<String, Object>> buyerAccepts(@RequestParam Map<String, String> q) {
        return accepts(q, true);
    }

    @GetMapping("/supplier/accepts")
    public Result<Map<String, Object>> supplierAccepts(@RequestParam Map<String, String> q) {
        return accepts(q, false);
    }

    @PostMapping("/buyer/accepts")
    public Result<Map<String, Object>> accept(@RequestBody Map<String, Object> body) {
        long id = settle.accept(body);
        return Result.ok(idNo(id, String.valueOf(biz.jdbc.queryForObject("SELECT no FROM sc_accept WHERE id=?", String.class, id))));
    }

    // ================= 退换货 =================

    @GetMapping("/buyer/returnable-accepts")
    public Result<List<Map<String, Object>>> returnable() {
        String me = biz.buyerScope();
        return Result.ok(biz.jdbc.queryForList("SELECT t.id value, CONCAT(t.no,' / ',p.name,IFNULL(CONCAT(' ',k.spec),''),' 可退换 ',(t.reject_qty-t.returned_qty)+0,k.unit) label FROM sc_accept t "
                + "JOIN bd_sku k ON k.id=t.sku_id JOIN bd_spu p ON p.id=k.spu_id WHERE t.deleted=0 AND t.reject_qty>t.returned_qty AND (? IS NULL OR t.buyer=?) ORDER BY t.id DESC", me, me));
    }

    static final String RET_SEL = "t.*, a.no accept_no, o.no order_no, s.name supplier_name, w.name warehouse_name, p.name spu_name, k.spec, k.unit";
    static final String RET_FROM = "sc_return t JOIN sc_accept a ON a.id=t.accept_id JOIN sc_order o ON o.id=t.order_id JOIN bd_supplier s ON s.id=t.supplier_id JOIN bd_warehouse w ON w.id=t.warehouse_id JOIN bd_sku k ON k.id=t.sku_id JOIN bd_spu p ON p.id=k.spu_id";

    private Result<Map<String, Object>> returnList(Map<String, String> q, int side) {
        List<String> c = new ArrayList<>(List.of("t.deleted=0"));
        List<Object> a = new ArrayList<>();
        if (side == 0) scope(c, a, true, "t.buyer", null);
        if (side == 1) {
            scope(c, a, false, null, "t.supplier_id");
            c.add("t.status NOT IN ('PENDING_APPROVAL','APPROVAL_REJECTED')");   // 审批通过前供应商看不到
        }
        if (side == 2) c.add("t.status IN ('REISSUING','REFUNDING','DONE')");
        Biz.eq(c, a, q, "status", "t.status");
        Biz.like(c, a, q.get("keyword"), "t.no", "a.no", "o.no", "p.name", "s.name");
        return Result.ok(biz.page(RET_SEL, RET_FROM, c, a, "t.id DESC", q));
    }

    @GetMapping("/buyer/returns")
    public Result<Map<String, Object>> buyerReturns(@RequestParam Map<String, String> q) {
        return returnList(q, 0);
    }

    @GetMapping("/supplier/returns")
    public Result<Map<String, Object>> supplierReturns(@RequestParam Map<String, String> q) {
        return returnList(q, 1);
    }

    @GetMapping("/wms/returns")
    public Result<Map<String, Object>> wmsReturns(@RequestParam Map<String, String> q) {
        return returnList(q, 2);
    }

    @PostMapping("/buyer/returns")
    public Result<Map<String, Object>> applyReturn(@RequestBody Map<String, Object> body) {
        long id = returns.apply(body);
        return Result.ok(idNo(id, String.valueOf(biz.jdbc.queryForObject("SELECT no FROM sc_return WHERE id=?", String.class, id))));
    }

    @PostMapping("/buyer/returns/{id}/cancel")
    public Result<Void> cancelReturn(@PathVariable long id) {
        returns.cancel(id);
        return Result.ok();
    }

    @PostMapping("/supplier/returns/{id}/handle")
    public Result<Void> handleReturn(@PathVariable long id, @RequestBody Map<String, Object> body) {
        returns.supplierHandle(id, body);
        return Result.ok();
    }

    @PostMapping("/supplier/returns/{id}/done")
    public Result<Void> doneReturn(@PathVariable long id, @RequestBody(required = false) Map<String, Object> body) {
        returns.done(id, body == null ? null : Biz.text(body, "note", "说明", 300));
        return Result.ok();
    }

    @PostMapping("/wms/returns/{id}/outbound")
    public Result<Void> returnOutbound(@PathVariable long id) {
        returns.outbound(id);
        return Result.ok();
    }

    // ================= 对账 =================

    static final String ST_SEL = "t.*, o.no order_no, a.no accept_no, s.name supplier_name, p.name spu_name, k.spec, k.unit, y.status pay_status, y.paid_at, y.pay_bank, y.pay_ref, s.bank_name payee_bank, RIGHT(s.bank_account,4) payee_tail";
    static final String ST_FROM = "sc_statement t JOIN sc_order o ON o.id=t.order_id JOIN sc_accept a ON a.id=t.accept_id JOIN bd_supplier s ON s.id=t.supplier_id JOIN bd_sku k ON k.id=a.sku_id JOIN bd_spu p ON p.id=k.spu_id LEFT JOIN sc_payable y ON y.statement_id=t.id";

    private Result<Map<String, Object>> statements(Map<String, String> q, boolean buyerSide) {
        List<String> c = new ArrayList<>(List.of("t.deleted=0"));
        List<Object> a = new ArrayList<>();
        scope(c, a, buyerSide, "t.buyer", "t.supplier_id");
        if (!buyerSide && !Biz.admin()) c.add("t.status<>'PENDING_BUYER'");   // 采购方核对前供应商看不到
        Biz.eq(c, a, q, "status", "t.status");
        Biz.like(c, a, q.get("keyword"), "t.no", "o.no", "a.no", "s.name", "t.invoice_no");
        return Result.ok(biz.page(ST_SEL, ST_FROM, c, a, "FIELD(t.status,'PENDING_BUYER','DISPUTED','PENDING_SUPPLIER','SUPPLIER_CONFIRMED','SETTLED'), t.id DESC", q));
    }

    @GetMapping("/buyer/statements")
    public Result<Map<String, Object>> buyerStatements(@RequestParam Map<String, String> q) {
        return statements(q, true);
    }

    @GetMapping("/supplier/statements")
    public Result<Map<String, Object>> supplierStatements(@RequestParam Map<String, String> q) {
        return statements(q, false);
    }

    @PostMapping("/buyer/statements/{id}/verify")
    public Result<Void> verify(@PathVariable long id, @RequestBody Map<String, Object> body) {
        settle.verify(id, body);
        return Result.ok();
    }

    @PostMapping("/buyer/statements/{id}/settle")
    public Result<Void> doSettle(@PathVariable long id, @RequestBody(required = false) Map<String, Object> body) {
        settle.settle(id, body);
        return Result.ok();
    }

    @PostMapping("/supplier/statements/{id}/confirm")
    public Result<Void> confirm(@PathVariable long id) {
        settle.supplierConfirm(id);
        return Result.ok();
    }

    @PostMapping("/supplier/statements/{id}/dispute")
    public Result<Void> dispute(@PathVariable long id, @RequestBody Map<String, Object> body) {
        settle.supplierDispute(id, Biz.text(body, "reason", "原因", 300));
        return Result.ok();
    }

    // ================= 质检报告 =================

    @GetMapping("/supplier/my-orders")
    public Result<List<Map<String, Object>>> myOrders() {
        Long sid = biz.supplierScope();
        return Result.ok(biz.jdbc.queryForList("SELECT o.id value, CONCAT(o.no,' / ',IFNULL(o.buyer_name,o.buyer)) label FROM sc_order o WHERE o.deleted=0 AND (? IS NULL OR o.supplier_id=?) "
                + "AND o.status NOT IN ('PENDING_APPROVAL','APPROVAL_REJECTED','CREATED','SUPPLIER_REJECTED','CANCELLED') ORDER BY o.id DESC LIMIT 200", sid, sid));
    }

    @PostMapping("/supplier/qc-reports")
    @Transactional
    public Result<Map<String, Object>> addQc(@RequestBody Map<String, Object> body) {
        long orderId = Biz.lng(body, "orderId", "订单");
        Map<String, Object> o = biz.one("SELECT * FROM sc_order WHERE id=? AND deleted=0", "订单不存在", orderId);
        Long sid = biz.supplierScope();
        if (sid != null && sid.longValue() != ((Number) o.get("supplier_id")).longValue()) throw new BizException(403, "只能为自己的订单上传质检报告");
        String concl = Biz.str(body, "conclusion");
        if (!"PASS".equals(concl) && !"FAIL".equals(concl)) throw new BizException("请选择质检结论");
        Long shipId = Biz.str(body, "shipmentId") == null ? null : Biz.lng(body, "shipmentId", "发货单");
        if (shipId != null) biz.one("SELECT id FROM sc_shipment WHERE id=? AND order_id=? AND deleted=0", "发货单不属于该订单", shipId, orderId);
        String no = docNos.next("QC");
        long id = biz.insert("INSERT INTO sc_qc_report (no,order_id,shipment_id,supplier_id,buyer,conclusion,remark,created_by,created_at) VALUES (?,?,?,?,?,?,?,?,?)",
                no, orderId, shipId, o.get("supplier_id"), o.get("buyer"), concl, Biz.text(body, "remark", "备注", 300), Biz.user(), Biz.now());
        biz.notifyUser((String) o.get("buyer"), false, "供应商上传了质检报告：" + no, "订单 " + o.get("no") + "，结论：" + ("PASS".equals(concl) ? "合格" : "不合格"), "ORDER", orderId, (String) o.get("no"));
        return Result.ok(idNo(id, no));
    }

    private Result<Map<String, Object>> qcList(Map<String, String> q, boolean buyerSide) {
        List<String> c = new ArrayList<>(List.of("t.deleted=0"));
        List<Object> a = new ArrayList<>();
        scope(c, a, buyerSide, "t.buyer", "t.supplier_id");
        Biz.eq(c, a, q, "conclusion", "t.conclusion");
        Biz.like(c, a, q.get("keyword"), "t.no", "o.no", "s.name");
        String from = "sc_qc_report t JOIN sc_order o ON o.id=t.order_id JOIN bd_supplier s ON s.id=t.supplier_id LEFT JOIN sc_shipment sh ON sh.id=t.shipment_id";
        return Result.ok(biz.page("t.*, o.no order_no, s.name supplier_name, sh.no shipment_no", from, c, a, "t.id DESC", q));
    }

    @GetMapping("/supplier/qc-reports")
    public Result<Map<String, Object>> supplierQc(@RequestParam Map<String, String> q) {
        return qcList(q, false);
    }

    @GetMapping("/buyer/qc-reports")
    public Result<Map<String, Object>> buyerQc(@RequestParam Map<String, String> q) {
        return qcList(q, true);
    }

    // ================= 绩效 =================

    /** 供应商绩效：交期达成率、验收合格率、响应及时率（24 小时内报价）。供应商只看自己，管理员看全部。 */
    @GetMapping("/supplier/performance")
    public Result<List<Map<String, Object>>> performance() {
        Long sid = biz.supplierScope();
        String sql = "SELECT s.id, s.code, s.name, "
                + "(SELECT COUNT(*) FROM sc_shipment h JOIN sc_order o ON o.id=h.order_id WHERE h.supplier_id=s.id AND h.status='SIGNED' AND h.deleted=0) ship_total, "
                + "(SELECT COUNT(*) FROM sc_shipment h JOIN sc_order o ON o.id=h.order_id WHERE h.supplier_id=s.id AND h.status='SIGNED' AND h.deleted=0 AND DATE(COALESCE(h.arrived_at,h.signed_at))<=o.delivery_date) ship_ontime, "
                + "(SELECT COALESCE(SUM(a.recv_qty),0) FROM sc_accept a WHERE a.supplier_id=s.id AND a.deleted=0) recv_total, "
                + "(SELECT COALESCE(SUM(a.accept_qty),0) FROM sc_accept a WHERE a.supplier_id=s.id AND a.deleted=0) accept_total, "
                + "(SELECT COUNT(*) FROM sc_quote q WHERE q.supplier_id=s.id AND q.status<>'WITHDRAWN' AND q.deleted=0) quote_total, "
                + "(SELECT COUNT(*) FROM sc_quote q JOIN sc_demand d ON d.id=q.demand_id WHERE q.supplier_id=s.id AND q.status<>'WITHDRAWN' AND q.deleted=0 AND TIMESTAMPDIFF(HOUR,d.created_at,q.created_at)<=24) quote_timely "
                + "FROM bd_supplier s WHERE s.deleted=0" + (sid == null ? "" : " AND s.id=" + sid) + " ORDER BY s.code";
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : biz.jdbc.queryForList(sql)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.get("id"));
            m.put("code", r.get("code"));
            m.put("name", r.get("name"));
            m.put("shipTotal", r.get("ship_total"));
            m.put("deliveryRate", rate(r.get("ship_ontime"), r.get("ship_total")));
            m.put("recvTotal", r.get("recv_total"));
            m.put("acceptRate", rate(r.get("accept_total"), r.get("recv_total")));
            m.put("quoteTotal", r.get("quote_total"));
            m.put("responseRate", rate(r.get("quote_timely"), r.get("quote_total")));
            out.add(m);
        }
        return Result.ok(out);
    }

    private static BigDecimal rate(Object num, Object den) {
        BigDecimal d = new BigDecimal(String.valueOf(den));
        if (d.signum() == 0) return null;
        return new BigDecimal(String.valueOf(num)).multiply(BigDecimal.valueOf(100)).divide(d, 1, RoundingMode.HALF_UP);
    }

    // ================= 历史查询 =================

    /** 采购方历史：已完结（验收/结算/取消）的订单，可按供应商和下单日期范围查 */
    @GetMapping("/buyer/history")
    public Result<Map<String, Object>> history(@RequestParam Map<String, String> q) {
        List<String> c = new ArrayList<>(List.of("t.deleted=0", "t.status IN ('ACCEPTED','CLOSED','CANCELLED','SUPPLIER_REJECTED')"));
        List<Object> a = new ArrayList<>();
        scope(c, a, true, "t.buyer", null);
        Biz.eq(c, a, q, "supplierId", "t.supplier_id");
        Biz.eq(c, a, q, "status", "t.status");
        if (q.get("from") != null && !q.get("from").isBlank()) {
            c.add("t.created_at>=?");
            a.add(q.get("from") + " 00:00:00");
        }
        if (q.get("to") != null && !q.get("to").isBlank()) {
            c.add("t.created_at<=?");
            a.add(q.get("to") + " 23:59:59");
        }
        Biz.like(c, a, q.get("keyword"), "t.no", "s.name");
        return Result.ok(biz.page(BuyerController.ORDER_SELECT, BuyerController.ORDER_FROM, c, a, "t.id DESC", q));
    }
}
