package com.chenglian.scm.sc;

import com.chenglian.scm.common.BizException;
import com.chenglian.scm.system.service.DocNoService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** 收货验收 → 自动生成对账单 → 采购方核对发票 → 供应商确认（生成应付账单）→ 采购方结算 */
@Service
@RequiredArgsConstructor
public class SettleService {

    private final Biz biz;
    private final DocNoService docNos;
    private final FulfillService fulfill;

    // ------------------------------------------------------------------ 验收

    @Transactional
    public long accept(Map<String, Object> body) {
        long shipId = Biz.lng(body, "shipmentId", "发货单");
        Map<String, Object> s = biz.one("SELECT * FROM sc_shipment WHERE id=? AND deleted=0 FOR UPDATE", "发货单不存在", shipId);
        String me = biz.buyerScope();
        if (me != null && !me.equals(s.get("buyer"))) throw new BizException(403, "只能验收自己订单的货物");
        if (!"SIGNED".equals(s.get("status"))) throw new BizException("货物签收入库后才能验收");
        if (!biz.jdbc.queryForList("SELECT id FROM sc_accept WHERE shipment_id=? AND deleted=0", shipId).isEmpty()) throw new BizException("该发货单已验收");
        Map<String, Object> item = biz.one("SELECT * FROM sc_shipment_item WHERE shipment_id=? ORDER BY id LIMIT 1", "发货单没有明细", shipId);
        BigDecimal recv = (BigDecimal) item.get("received_qty");
        if (recv.signum() <= 0) throw new BizException("实收数量为 0，无需验收");
        BigDecimal ok = Biz.str(body, "acceptQty") == null ? recv : Biz.decZero(body, "acceptQty", "合格数量");
        if (ok.compareTo(recv) > 0) throw new BizException("合格数量不能超过实收数量 " + recv.stripTrailingZeros().toPlainString());
        BigDecimal bad = recv.subtract(ok);
        String result = acceptResult(ok, bad);
        long orderId = ((Number) s.get("order_id")).longValue();
        String no = docNos.next("AC");
        long id = biz.insert("INSERT INTO sc_accept (no,shipment_id,order_id,supplier_id,buyer,sku_id,recv_qty,accept_qty,reject_qty,result,remark,created_by,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                no, shipId, orderId, s.get("supplier_id"), s.get("buyer"), item.get("sku_id"), recv, ok, bad, result, Biz.text(body, "remark", "备注", 300), Biz.user(), Biz.now());
        biz.jdbc.update("UPDATE sc_order_item SET accepted_qty=accepted_qty+? WHERE id=?", ok, item.get("order_item_id"));
        long sid = ((Number) s.get("supplier_id")).longValue();
        if (bad.signum() > 0) {
            fulfill.newException("QUALITY", shipId, orderId, "验收不合格 " + bad.stripTrailingZeros().toPlainString() + "（" + no + "）" + (Biz.text(body, "remark", "备注", 300) == null ? "" : "：" + Biz.text(body, "remark", "备注", 300)));
            biz.notifySupplier(sid, true, "验收不合格：" + no, "不合格 " + bad.stripTrailingZeros().toPlainString() + "，采购方可能发起退换货", "ACCEPT", id, no);
        }
        if (ok.signum() > 0) {
            BigDecimal price = (BigDecimal) biz.one("SELECT price FROM sc_order_item WHERE id=?", "订单明细不存在", item.get("order_item_id")).get("price");
            String sn = docNos.next("ST");
            long stId = biz.insert("INSERT INTO sc_statement (no,accept_id,order_id,supplier_id,buyer,qty,amount,status,created_by,created_at) VALUES (?,?,?,?,?,?,?,?,?,?)",
                    sn, id, orderId, sid, s.get("buyer"), ok, statementAmount(ok, price), "PENDING_BUYER", "system", Biz.now());
            biz.notifyUser((String) s.get("buyer"), false, "对账单已生成：" + sn, "验收合格 " + ok.stripTrailingZeros().toPlainString() + "，请核对金额、数量和发票", "STATEMENT", stId, sn);
        }
        refreshOrder(orderId);
        return id;
    }

    /** 验收结论：全部合格 PASS，全部不合格 FAIL，其余 PARTIAL */
    static String acceptResult(BigDecimal ok, BigDecimal bad) {
        return bad.signum() == 0 ? "PASS" : ok.signum() == 0 ? "FAIL" : "PARTIAL";
    }

    /** 对账金额 = 合格数量 × 订单单价，四舍五入到分 */
    static BigDecimal statementAmount(BigDecimal acceptedQty, BigDecimal price) {
        return acceptedQty.multiply(price).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    /** 订单全部验收 → ACCEPTED；ACCEPTED 且对账单都已结算 → CLOSED */
    public void refreshOrder(long orderId) {
        Map<String, Object> t = biz.jdbc.queryForMap("SELECT COALESCE(SUM(qty),0) q, COALESCE(SUM(accepted_qty),0) a FROM sc_order_item WHERE order_id=?", orderId);
        if (((BigDecimal) t.get("a")).compareTo((BigDecimal) t.get("q")) >= 0 && ((BigDecimal) t.get("q")).signum() > 0) {
            biz.jdbc.update("UPDATE sc_order SET status='ACCEPTED', updated_at=? WHERE id=? AND status IN ('IN_PRODUCTION','PARTIAL_SHIPPED','SHIPPED','PARTIAL_RECEIVED','RECEIVED')", Biz.now(), orderId);
        }
        Long open = biz.jdbc.queryForObject("SELECT COUNT(*) FROM sc_statement WHERE order_id=? AND status<>'SETTLED' AND deleted=0", Long.class, orderId);
        if (open != null && open == 0) biz.jdbc.update("UPDATE sc_order SET status='CLOSED', updated_at=? WHERE id=? AND status='ACCEPTED'", Biz.now(), orderId);
    }

    // ------------------------------------------------------------------ 对账

    private Map<String, Object> stmt(long id, boolean buyerSide) {
        Map<String, Object> s = biz.one("SELECT * FROM sc_statement WHERE id=? AND deleted=0 FOR UPDATE", "对账单不存在", id);
        if (buyerSide) {
            String me = biz.buyerScope();
            if (me != null && !me.equals(s.get("buyer"))) throw new BizException(403, "只能操作自己的对账单");
        } else {
            Long sid = biz.supplierScope();
            if (sid != null && sid.longValue() != ((Number) s.get("supplier_id")).longValue()) throw new BizException(403, "只能操作自己的对账单");
        }
        return s;
    }

    /** 采购方核对：发票号必填，发票金额必须与对账金额一致 */
    @Transactional
    public void verify(long id, Map<String, Object> body) {
        Map<String, Object> s = stmt(id, true);
        if (!List.of("PENDING_BUYER", "DISPUTED").contains(s.get("status"))) throw new BizException("该对账单当前不能核对");
        String inv = Biz.str(body, "invoiceNo");
        if (inv == null) throw new BizException("请填写发票号");
        BigDecimal amt = (BigDecimal) s.get("amount");
        BigDecimal invAmt = Biz.str(body, "invoiceAmount") == null ? amt : Biz.dec(body, "invoiceAmount", "发票金额");
        if (invAmt.compareTo(amt) != 0) throw new BizException("发票金额 " + invAmt + " 与对账金额 " + amt + " 不一致，请核对后再提交");
        biz.jdbc.update("UPDATE sc_statement SET invoice_no=?, invoice_amount=?, status='PENDING_SUPPLIER', dispute_reason=NULL, verified_at=?, updated_by=?, updated_at=? WHERE id=?", inv, invAmt, Biz.now(), Biz.user(), Biz.now(), id);
        biz.notifySupplier(((Number) s.get("supplier_id")).longValue(), false, "对账单待确认：" + s.get("no"), "金额 " + amt + " 元，发票 " + inv, "STATEMENT", id, (String) s.get("no"));
    }

    @Transactional
    public void supplierConfirm(long id) {
        Map<String, Object> s = stmt(id, false);
        if (!"PENDING_SUPPLIER".equals(s.get("status"))) throw new BizException("该对账单当前不能确认");
        biz.jdbc.update("UPDATE sc_statement SET status='SUPPLIER_CONFIRMED', confirmed_at=?, updated_by=?, updated_at=? WHERE id=?", Biz.now(), Biz.user(), Biz.now(), id);
        biz.jdbc.update("INSERT INTO sc_payable (statement_id,supplier_id,buyer,amount,status,created_at) VALUES (?,?,?,?,?,?)", id, s.get("supplier_id"), s.get("buyer"), s.get("amount"), "UNPAID", Biz.now());
        biz.notifyUser((String) s.get("buyer"), false, "供应商已确认对账单：" + s.get("no"), "已生成应付账单 " + s.get("amount") + " 元，请安排结算", "STATEMENT", id, (String) s.get("no"));
    }

    @Transactional
    public void supplierDispute(long id, String reason) {
        Map<String, Object> s = stmt(id, false);
        if (!"PENDING_SUPPLIER".equals(s.get("status"))) throw new BizException("该对账单当前不能提出异议");
        if (reason == null || reason.isBlank()) throw new BizException("请填写异议原因");
        biz.jdbc.update("UPDATE sc_statement SET status='DISPUTED', dispute_reason=?, updated_by=?, updated_at=? WHERE id=?", reason.strip(), Biz.user(), Biz.now(), id);
        biz.notifyUser((String) s.get("buyer"), true, "对账单有异议：" + s.get("no"), reason.strip(), "STATEMENT", id, (String) s.get("no"));
    }

    /** 付款方式代码（库里仍存在 pay_bank 列），与前端 utils/payOrgs.js 保持一致 */
    static final java.util.Set<String> PAY_ORGS = java.util.Set.of("visa", "mastercard", "unionpay", "amex", "jcb", "discover", "diners", "maestro", "rupay", "mir", "elo", "troy", "wechat", "alipay", "cloudpay", "paypal", "applepay", "googlepay", "samsungpay", "bank", "other");

    @Transactional
    public void settle(long id, Map<String, Object> body) {
        String bank = body == null ? null : Biz.str(body, "payBank");
        if (bank == null || !PAY_ORGS.contains(bank)) throw new BizException("请选择付款方式");
        Map<String, Object> s = stmt(id, true);
        if (!"SUPPLIER_CONFIRMED".equals(s.get("status"))) throw new BizException("供应商确认后才能结算");
        biz.jdbc.update("UPDATE sc_statement SET status='SETTLED', settled_at=?, updated_by=?, updated_at=? WHERE id=?", Biz.now(), Biz.user(), Biz.now(), id);
        biz.jdbc.update("UPDATE sc_payable SET status='PAID', paid_at=?, paid_by=?, pay_bank=?, pay_ref=? WHERE statement_id=?", Biz.now(), Biz.user(), bank, Biz.str(body, "payRef"), id);
        biz.notifySupplier(((Number) s.get("supplier_id")).longValue(), false, "对账单已结算：" + s.get("no"), "金额 " + s.get("amount") + " 元", "STATEMENT", id, (String) s.get("no"));
        refreshOrder(((Number) s.get("order_id")).longValue());
    }
}
