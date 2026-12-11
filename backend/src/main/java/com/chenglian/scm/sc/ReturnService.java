package com.chenglian.scm.sc;

import com.chenglian.scm.common.BizException;
import com.chenglian.scm.system.service.DocNoService;
import com.chenglian.scm.workflow.DocApprovalHandler;
import com.chenglian.scm.workflow.StepDef;
import com.chenglian.scm.workflow.WorkflowService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** 退换货：采购方对验收不合格的数量申请（按流程规则审批）→ 供应商选择补发或退款 → 仓储退货出库 → 供应商办结 */
@Service
@RequiredArgsConstructor
public class ReturnService implements DocApprovalHandler {

    private final Biz biz;
    private final DocNoService docNos;
    private final WorkflowService wf;
    private final StockService stock;
    private final SettleService settle;

    @Override
    public String docType() {
        return "RETURN";
    }

    @Override
    @Transactional
    public void onApproved(Long id) {
        if (biz.jdbc.update("UPDATE sc_return SET status='APPLIED', updated_at=? WHERE id=? AND status='PENDING_APPROVAL'", Biz.now(), id) == 0) return;
        Map<String, Object> r = ret(id);
        biz.notifySupplier(((Number) r.get("supplier_id")).longValue(), true, "收到退换货申请：" + r.get("no"), "数量 " + r.get("qty") + "，原因：" + r.get("reason") + "，请选择补发或退款", "RETURN", id, (String) r.get("no"));
    }

    @Override
    @Transactional
    public void onRejected(Long id, String comment) {
        if (biz.jdbc.update("UPDATE sc_return SET status='APPROVAL_REJECTED', handle_note=?, updated_at=? WHERE id=? AND status='PENDING_APPROVAL'", comment, Biz.now(), id) == 0) return;
        release(ret(id));
    }

    private Map<String, Object> ret(long id) {
        return biz.one("SELECT * FROM sc_return WHERE id=? AND deleted=0 FOR UPDATE", "退换货单不存在", id);
    }

    private void release(Map<String, Object> r) {
        biz.jdbc.update("UPDATE sc_accept SET returned_qty=returned_qty-? WHERE id=?", r.get("qty"), r.get("accept_id"));
    }

    @Transactional
    public long apply(Map<String, Object> body) {
        long acceptId = Biz.lng(body, "acceptId", "验收单");
        Map<String, Object> a = biz.one("SELECT * FROM sc_accept WHERE id=? AND deleted=0 FOR UPDATE", "验收单不存在", acceptId);
        String me = biz.buyerScope();
        if (me != null && !me.equals(a.get("buyer"))) throw new BizException(403, "只能对自己的验收单申请退换货");
        String type = Biz.str(body, "returnType");
        if (!List.of("RETURN", "EXCHANGE").contains(type)) throw new BizException("请选择退货或换货");
        String reason = Biz.text(body, "reason", "原因", 300);
        if (reason == null) throw new BizException("请填写退换货原因");
        BigDecimal left = ((BigDecimal) a.get("reject_qty")).subtract((BigDecimal) a.get("returned_qty"));
        BigDecimal qty = Biz.str(body, "qty") == null ? left : Biz.dec(body, "qty", "数量");
        if (qty.signum() <= 0 || qty.compareTo(left) > 0) throw new BizException("该验收单可申请退换货的不合格数量为 " + left.stripTrailingZeros().toPlainString());
        Map<String, Object> o = biz.one("SELECT warehouse_id FROM sc_order WHERE id=?", "订单不存在", a.get("order_id"));
        boolean approval = biz.needApproval("RETURN", null);
        String no = docNos.next("RT");
        long id = biz.insert("INSERT INTO sc_return (no,accept_id,order_id,supplier_id,buyer,warehouse_id,sku_id,return_type,qty,reason,status,created_by,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                no, acceptId, a.get("order_id"), a.get("supplier_id"), a.get("buyer"), o.get("warehouse_id"), a.get("sku_id"), type, qty, reason, approval ? "PENDING_APPROVAL" : "APPLIED", Biz.user(), Biz.now());
        biz.jdbc.update("UPDATE sc_accept SET returned_qty=returned_qty+? WHERE id=?", qty, acceptId);
        if (approval) {
            wf.start("RETURN", id, no, List.of(new StepDef("退换货审批", biz.approverRole("RETURN"), reason)), Biz.user());
        } else {
            biz.notifySupplier(((Number) a.get("supplier_id")).longValue(), true, "收到退换货申请：" + no, "数量 " + qty.stripTrailingZeros().toPlainString() + "，原因：" + reason + "，请选择补发或退款", "RETURN", id, no);
        }
        return id;
    }

    @Transactional
    public void cancel(long id) {
        Map<String, Object> r = ret(id);
        String me = biz.buyerScope();
        if (me != null && !me.equals(r.get("buyer"))) throw new BizException(403, "只能取消自己的退换货单");
        String st = (String) r.get("status");
        if (!List.of("PENDING_APPROVAL", "APPLIED", "APPROVAL_REJECTED").contains(st)) throw new BizException("供应商已处理，不能取消");
        if ("PENDING_APPROVAL".equals(st)) wf.cancelOpen("RETURN", id);
        if (!"APPROVAL_REJECTED".equals(st)) release(r);   // 审批驳回时已经释放
        biz.jdbc.update("UPDATE sc_return SET status='CANCELLED', updated_at=? WHERE id=?", Biz.now(), id);
    }

    /** 供应商选择处理方式：补发（订单数量重新开放发货）或退款（订单数量与金额相应减少） */
    @Transactional
    public void supplierHandle(long id, Map<String, Object> body) {
        Map<String, Object> r = ret(id);
        Long sid = biz.supplierScope();
        if (sid != null && sid.longValue() != ((Number) r.get("supplier_id")).longValue()) throw new BizException(403, "只能处理自己的退换货单");
        if (!"APPLIED".equals(r.get("status"))) throw new BizException("该退换货单当前不能处理");
        String way = Biz.str(body, "way");
        if (!List.of("REISSUE", "REFUND").contains(way)) throw new BizException("请选择补发或退款");
        BigDecimal qty = (BigDecimal) r.get("qty");
        long orderId = ((Number) r.get("order_id")).longValue();
        Map<String, Object> item = biz.one("SELECT i.* FROM sc_order_item i WHERE i.order_id=? AND i.sku_id=? ORDER BY i.id LIMIT 1", "订单明细不存在", orderId, r.get("sku_id"));
        long itemId = ((Number) item.get("id")).longValue();
        if ("REISSUE".equals(way)) {
            biz.jdbc.update("UPDATE sc_order_item SET shipped_qty=GREATEST(shipped_qty-?,0), received_qty=GREATEST(received_qty-?,0) WHERE id=?", qty, qty, itemId);
            biz.jdbc.update("UPDATE sc_order SET status='PARTIAL_SHIPPED', updated_at=? WHERE id=? AND status IN ('RECEIVED','PARTIAL_RECEIVED')", Biz.now(), orderId);
        } else {
            biz.jdbc.update("UPDATE sc_order_item SET qty=qty-?, shipped_qty=GREATEST(shipped_qty-?,0), received_qty=GREATEST(received_qty-?,0) WHERE id=?", qty, qty, qty, itemId);
            biz.jdbc.update("UPDATE sc_order_item SET amount=qty*price WHERE id=?", itemId);   // 单独更新：同一条 UPDATE 里 MySQL 按从左到右赋值，amount 会读到已减过的 qty
            biz.jdbc.update("UPDATE sc_order SET total_amount=(SELECT COALESCE(SUM(amount),0) FROM sc_order_item WHERE order_id=?), updated_at=? WHERE id=?", orderId, Biz.now(), orderId);
        }
        biz.jdbc.update("UPDATE sc_return SET status=?, handle_way=?, handle_note=?, updated_by=?, updated_at=? WHERE id=?",
                "REISSUE".equals(way) ? "REISSUING" : "REFUNDING", way, Biz.text(body, "note", "说明", 300), Biz.user(), Biz.now(), id);
        biz.notifyRole("WH_ADMIN", false, "退货待出库：" + r.get("no"), "数量 " + qty.stripTrailingZeros().toPlainString() + "，请办理退货出库", "RETURN", id, (String) r.get("no"));
        biz.notifyUser((String) r.get("buyer"), false, "供应商已处理退换货：" + r.get("no"), "REISSUE".equals(way) ? "将补发" : "将退款", "RETURN", id, (String) r.get("no"));
        settle.refreshOrder(orderId);
    }

    /** 仓储办理退货出库：先进先出扣库存，生成退货出库单 */
    @Transactional
    public void outbound(long id) {
        Map<String, Object> r = ret(id);
        if (!List.of("REISSUING", "REFUNDING").contains(r.get("status"))) throw new BizException("供应商处理后才能办理退货出库");
        if (r.get("outbound_no") != null) throw new BizException("已办理过退货出库");
        String no = docNos.next("OUT");
        BigDecimal qty = (BigDecimal) r.get("qty");
        stock.deduct(((Number) r.get("warehouse_id")).longValue(), ((Number) r.get("sku_id")).longValue(), qty, null, "OUTBOUND", "RETURN", no, "退货出库 " + r.get("no"));
        long oid = biz.insert("INSERT INTO sc_outbound (no,warehouse_id,type,ref_no,supplier_id,reason,created_by,created_at) VALUES (?,?,?,?,?,?,?,?)", no, r.get("warehouse_id"), "RETURN", r.get("no"), r.get("supplier_id"), "验收不合格退货", Biz.user(), Biz.now());
        biz.jdbc.update("INSERT INTO sc_outbound_item (outbound_id,sku_id,qty) VALUES (?,?,?)", oid, r.get("sku_id"), qty);
        biz.jdbc.update("UPDATE sc_return SET outbound_no=?, updated_at=? WHERE id=?", no, Biz.now(), id);
        biz.notifySupplier(((Number) r.get("supplier_id")).longValue(), false, "退货已出库：" + r.get("no"), "出库单 " + no + "，请按所选方式办结", "RETURN", id, (String) r.get("no"));
    }

    @Transactional
    public void done(long id, String note) {
        Map<String, Object> r = ret(id);
        Long sid = biz.supplierScope();
        if (sid != null && sid.longValue() != ((Number) r.get("supplier_id")).longValue()) throw new BizException(403, "只能办结自己的退换货单");
        if (!List.of("REISSUING", "REFUNDING").contains(r.get("status"))) throw new BizException("该退换货单当前不能办结");
        if (r.get("outbound_no") == null) throw new BizException("仓储尚未办理退货出库");
        biz.jdbc.update("UPDATE sc_return SET status='DONE', handle_note=CONCAT_WS('；',handle_note,?), updated_at=? WHERE id=?", note, Biz.now(), id);
        biz.notifyUser((String) r.get("buyer"), false, "退换货已办结：" + r.get("no"), "REISSUE".equals(r.get("handle_way")) ? "供应商将重新发货，请留意物流追踪" : "退款已办理", "RETURN", id, (String) r.get("no"));
    }
}
