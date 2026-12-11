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
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 采购订单的状态流转：创建（含审批）、取消、重新排期、供应商接单/拒单、生产反馈。同时是订单审批的回调。 */
@Service
@RequiredArgsConstructor
public class OrderService implements DocApprovalHandler {

    private final Biz biz;
    private final DocNoService docNos;
    private final WorkflowService wf;

    @Override
    public String docType() {
        return "ORDER";
    }

    @Override
    @Transactional
    public void onApproved(Long id) {
        int n = biz.jdbc.update("UPDATE sc_order SET status='CREATED', reason=NULL, updated_at=? WHERE id=? AND status='PENDING_APPROVAL'", Biz.now(), id);
        if (n == 0) return;
        Map<String, Object> o = biz.one("SELECT no, supplier_id, total_amount FROM sc_order WHERE id=?", "订单不存在", id);
        biz.notifySupplier(((Number) o.get("supplier_id")).longValue(), false, "收到新订单：" + o.get("no"), "订单金额 " + o.get("total_amount") + " 元，请尽快确认接单或说明拒单原因", "ORDER", id, String.valueOf(o.get("no")));
    }

    @Override
    @Transactional
    public void onRejected(Long id, String comment) {
        biz.jdbc.update("UPDATE sc_order SET status='APPROVAL_REJECTED', reason=?, updated_at=? WHERE id=? AND status='PENDING_APPROVAL'", comment, Biz.now(), id);
    }

    /** 从已选定报价的需求生成订单 */
    @Transactional
    public long create(Map<String, Object> body) {
        long demandId = Biz.lng(body, "demandId", "需求");
        Map<String, Object> d = biz.one("SELECT * FROM sc_demand WHERE id=? AND deleted=0 FOR UPDATE", "需求不存在", demandId);   // 加锁：防止连点两次生成两张订单
        checkBuyer(d);
        if (!"CONFIRMED".equals(d.get("status"))) throw new BizException("只有已选定报价的需求才能生成订单，请先到「报价查看」里选定一份报价");
        Map<String, Object> q = biz.one("SELECT * FROM sc_quote WHERE id=?", "报价不存在", d.get("selected_quote_id"));
        BigDecimal dq = (BigDecimal) d.get("qty"), qq = (BigDecimal) q.get("qty");
        BigDecimal qty = Biz.str(body, "qty") == null ? dq.min(qq) : Biz.dec(body, "qty", "订购数量");
        if (qty.compareTo(qq) > 0) throw new BizException("订购数量不能超过供应商的可供数量 " + qq.stripTrailingZeros().toPlainString());
        LocalDate expect = ((java.sql.Date) d.get("expect_date")).toLocalDate(), earliest = ((java.sql.Date) q.get("earliest_date")).toLocalDate();
        LocalDate delivery = Biz.str(body, "deliveryDate") == null ? (expect.isAfter(earliest) ? expect : earliest) : Biz.dateAhead(body, "deliveryDate", "交期").toLocalDate();
        if (delivery.isBefore(earliest)) throw new BizException("交期不能早于供应商报价的最早交期 " + earliest);
        if (delivery.isBefore(LocalDate.now())) throw new BizException("交期不能早于今天。需求的期望交期已过，请手动选一个新的交期");
        Map<String, Object> w = biz.one("SELECT name, address FROM bd_warehouse WHERE id=?", "收货仓库不存在", d.get("warehouse_id"));
        String address = Biz.str(body, "address") != null ? Biz.str(body, "address") : (w.get("name") + (w.get("address") == null ? "" : "，" + w.get("address")));
        BigDecimal price = (BigDecimal) q.get("price");
        BigDecimal amount = price.multiply(qty).setScale(2, RoundingMode.HALF_UP);
        long supplierId = ((Number) q.get("supplier_id")).longValue();
        String no = docNos.next("PO");
        boolean approval = biz.needApproval("ORDER", amount);
        long id = biz.insert("INSERT INTO sc_order (no,demand_id,quote_id,supplier_id,buyer,buyer_name,warehouse_id,address,delivery_date,total_amount,status,remark,created_by,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                no, demandId, q.get("id"), supplierId, d.get("buyer"), d.get("buyer_name"), d.get("warehouse_id"), address, java.sql.Date.valueOf(delivery), amount,
                approval ? "PENDING_APPROVAL" : "CREATED", Biz.text(body, "remark", "备注", 300), Biz.user(), Biz.now());
        biz.jdbc.update("INSERT INTO sc_order_item (order_id,sku_id,qty,price,amount) VALUES (?,?,?,?,?)", id, d.get("sku_id"), qty, price, amount);
        biz.jdbc.update("UPDATE sc_demand SET status='ORDERED', updated_at=? WHERE id=?", Biz.now(), demandId);
        biz.jdbc.update("UPDATE sc_quote SET status='REJECTED' WHERE demand_id=? AND id<>? AND status='SUBMITTED'", demandId, q.get("id"));
        if (approval) {
            String reason = "订单金额 " + amount + " 元，达到审批阈值";
            wf.start("ORDER", id, no, List.of(new StepDef("订单审批", biz.approverRole("ORDER"), reason)), Biz.user());
        } else {
            onCreatedDirect(id, no, supplierId, amount);
        }
        return id;
    }

    private void onCreatedDirect(long id, String no, long supplierId, BigDecimal amount) {
        biz.notifySupplier(supplierId, false, "收到新订单：" + no, "订单金额 " + amount + " 元，请尽快确认接单或说明拒单原因", "ORDER", id, no);
    }

    private void checkBuyer(Map<String, Object> row) {
        String scope = biz.buyerScope();
        if (scope != null && !scope.equals(row.get("buyer"))) throw new BizException(403, "只能操作自己的单据");
    }

    private Map<String, Object> order(long id) {
        return biz.one("SELECT * FROM sc_order WHERE id=? AND deleted=0", "订单不存在", id);
    }

    /** 采购方取消：只能在供应商确认之前取消 */
    @Transactional
    public void cancel(long id, String reason) {
        Map<String, Object> o = order(id);
        checkBuyer(o);
        String st = (String) o.get("status");
        if (!List.of("PENDING_APPROVAL", "APPROVAL_REJECTED", "CREATED", "SUPPLIER_REJECTED").contains(st)) {
            throw new BizException("供应商已确认接单的订单不能直接取消，如需取消请和供应商协商，或走退换货流程");
        }
        if ("PENDING_APPROVAL".equals(st)) wf.cancelOpen("ORDER", id);
        biz.jdbc.update("UPDATE sc_order SET status='CANCELLED', reason=?, updated_at=? WHERE id=?", reason, Biz.now(), id);
        if (!"SUPPLIER_REJECTED".equals(st)) reopenDemand(o.get("demand_id"), null);
        if ("CREATED".equals(st)) {
            biz.notifySupplier(((Number) o.get("supplier_id")).longValue(), true, "订单已取消：" + o.get("no"), "采购方取消了订单" + (reason == null ? "" : "，原因：" + reason), "ORDER", id, (String) o.get("no"));
        }
    }

    /** 审批被驳回后，修改（或原样）重新提交 */
    @Transactional
    public void resubmit(long id) {
        Map<String, Object> o = order(id);
        checkBuyer(o);
        if (!"APPROVAL_REJECTED".equals(o.get("status"))) throw new BizException("只有审批被驳回的订单才能重新提交");
        biz.jdbc.update("UPDATE sc_order SET status='PENDING_APPROVAL', updated_at=? WHERE id=?", Biz.now(), id);
        String reason = "订单金额 " + o.get("total_amount") + " 元，达到审批阈值";
        wf.start("ORDER", id, (String) o.get("no"), List.of(new StepDef("订单审批", biz.approverRole("ORDER"), reason)), Biz.user());
    }

    /** 延期后重新排期：采购方与供应商协商后修改交期 */
    @Transactional
    public void reschedule(long id, java.sql.Date date) {
        Map<String, Object> o = order(id);
        checkBuyer(o);
        if (!List.of("CONFIRMED", "IN_PRODUCTION", "PARTIAL_SHIPPED").contains(o.get("status"))) throw new BizException("当前状态不能重新排期");
        if (date.toLocalDate().isBefore(LocalDate.now())) throw new BizException("交期不能早于今天。需求的期望交期已过，请手动选一个新的交期");
        biz.jdbc.update("UPDATE sc_order SET delivery_date=?, delay_warn=0, updated_at=? WHERE id=?", date, Biz.now(), id);
        biz.notifySupplier(((Number) o.get("supplier_id")).longValue(), false, "订单交期已调整：" + o.get("no"), "新交期 " + date, "ORDER", id, (String) o.get("no"));
    }

    /** 供应商接单 */
    @Transactional
    public void confirm(long id) {
        Map<String, Object> o = supplierOrder(id);
        if (!"CREATED".equals(o.get("status"))) throw new BizException("订单当前不是待接单状态");
        biz.jdbc.update("UPDATE sc_order SET status='CONFIRMED', confirmed_at=?, updated_at=? WHERE id=?", Biz.now(), Biz.now(), id);
        biz.notifyUser((String) o.get("buyer"), false, "供应商已接单：" + o.get("no"), "订单已确认，供应商将安排生产并反馈进度", "ORDER", id, (String) o.get("no"));
    }

    /** 供应商拒单：必须写原因，需求回到可重新选择报价的状态 */
    @Transactional
    public void reject(long id, String reason) {
        if (reason == null || reason.isBlank()) throw new BizException("拒绝接单必须填写原因");
        Map<String, Object> o = supplierOrder(id);
        if (!"CREATED".equals(o.get("status"))) throw new BizException("订单当前不是待接单状态");
        biz.jdbc.update("UPDATE sc_order SET status='SUPPLIER_REJECTED', reason=?, updated_at=? WHERE id=?", reason.strip(), Biz.now(), id);
        reopenDemand(o.get("demand_id"), o.get("quote_id"));
        biz.notifyUser((String) o.get("buyer"), true, "供应商拒绝接单：" + o.get("no"), "原因：" + reason.strip() + "。需求已回到「已有报价」，可以选定其他供应商的报价重新下单", "ORDER", id, (String) o.get("no"));
    }

    /** 生产反馈：阶段、预计完成时间、异常；预计完成晚于交期时向采购方发延期预警 */
    @Transactional
    public void feedback(long id, Map<String, Object> body) {
        Map<String, Object> o = supplierOrder(id);
        if (!List.of("CONFIRMED", "IN_PRODUCTION").contains(o.get("status"))) throw new BizException("订单当前不在生产阶段，不能提交生产反馈");
        String stage = Biz.str(body, "stage");
        if (stage == null || !List.of("PREPARING", "PRODUCING", "QC", "PACKING", "READY").contains(stage)) throw new BizException("请选择生产阶段");
        java.sql.Date expect = Biz.str(body, "expectFinish") == null ? null : Biz.dateAhead(body, "expectFinish", "预计完成时间");
        String ex = Biz.text(body, "exceptionNote", "异常说明", 300);
        biz.jdbc.update("INSERT INTO sc_prod_feedback (order_id,stage,expect_finish,exception_note,created_by,created_at) VALUES (?,?,?,?,?,?)", id, stage, expect, ex, Biz.user(), Biz.now());
        biz.jdbc.update("UPDATE sc_order SET status='IN_PRODUCTION', updated_at=? WHERE id=?", Biz.now(), id);
        String no = (String) o.get("no"), buyer = (String) o.get("buyer");
        boolean late = expect != null && expect.toLocalDate().isAfter(((java.sql.Date) o.get("delivery_date")).toLocalDate());
        if (late) {
            biz.jdbc.update("UPDATE sc_order SET delay_warn=1 WHERE id=?", id);
            biz.notifyUser(buyer, true, "延期预警：" + no, "供应商预计完成时间 " + expect + " 晚于订单交期 " + o.get("delivery_date") + "，请与供应商协商并在订单里重新排期", "ORDER", id, no);
        }
        if (ex != null) {
            biz.notifyUser(buyer, true, "生产异常：" + no, ex, "ORDER", id, no);
        }
    }

    private Map<String, Object> supplierOrder(long id) {
        Map<String, Object> o = order(id);
        Long sid = biz.supplierScope();
        if (sid != null && sid.longValue() != ((Number) o.get("supplier_id")).longValue()) throw new BizException(403, "只能操作自己的订单");
        return o;
    }

    /** 订单退回「待选报价」：被拒单或取消后，需求重新开放选择。badQuoteId 是要排除的报价（拒单时） */
    public void reopenDemand(Object demandId, Object badQuoteId) {
        if (demandId == null) return;
        biz.jdbc.update("UPDATE sc_quote SET status='SUBMITTED' WHERE demand_id=? AND status IN ('REJECTED','SELECTED')", demandId);
        if (badQuoteId != null) biz.jdbc.update("UPDATE sc_quote SET status='REJECTED' WHERE id=?", badQuoteId);
        biz.jdbc.update("UPDATE sc_demand SET status='QUOTED', selected_quote_id=NULL, updated_at=? WHERE id=? AND status IN ('CONFIRMED','ORDERED')", Biz.now(), demandId);
    }
}
