package com.chenglian.scm.sc;

import com.chenglian.scm.common.BizException;
import com.chenglian.scm.system.service.DocNoService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 履约：发货申请 → 仓储审核 → 物流单 → 在途节点 → 到达 → 收货确认（自动入库、更新订单、通知采购方验收） */
@Service
@RequiredArgsConstructor
public class FulfillService {

    private final Biz biz;
    private final DocNoService docNos;
    private final StockService stock;

    private static final List<String> SHIPPABLE = List.of("CONFIRMED", "IN_PRODUCTION", "PARTIAL_SHIPPED", "SHIPPED", "PARTIAL_RECEIVED");

    // ------------------------------------------------------------------ 供应商：发货申请

    @Transactional
    public long createShipment(Map<String, Object> body) {
        Long sid = biz.supplierScope();
        if (sid == null) throw new BizException("请使用供应商账号提交发货申请");
        long orderId = Biz.lng(body, "orderId", "订单");
        Map<String, Object> o = biz.one("SELECT * FROM sc_order WHERE id=? AND deleted=0 FOR UPDATE", "订单不存在", orderId);
        if (sid.longValue() != ((Number) o.get("supplier_id")).longValue()) throw new BizException(403, "只能为自己的订单发货");
        if (!SHIPPABLE.contains(o.get("status"))) throw new BizException("订单当前状态不能发货（需要先接单）");
        Map<String, Object> item = biz.one("SELECT * FROM sc_order_item WHERE order_id=? ORDER BY id LIMIT 1", "订单没有明细", orderId);
        BigDecimal remain = ((BigDecimal) item.get("qty")).subtract((BigDecimal) item.get("shipped_qty"));
        if (remain.signum() <= 0) throw new BizException("该订单的数量已全部发货");
        BigDecimal qty = Biz.str(body, "qty") == null ? remain : Biz.dec(body, "qty", "发货数量");
        if (qty.compareTo(remain) > 0) throw new BizException("发货数量不能超过订单剩余未发数量 " + remain.stripTrailingZeros().toPlainString());
        String method = Biz.str(body, "shipMethod");
        if (method == null || !List.of("EXPRESS", "LTL", "FTL", "SELF", "OTHER").contains(method)) throw new BizException("请选择物流方式");
        String trackingNo = Biz.str(body, "trackingNo");
        if (trackingNo == null && !List.of("SELF", "OTHER").contains(method)) throw new BizException("请填写物流单号");
        java.sql.Date shipDate = Biz.str(body, "shipDate") == null ? java.sql.Date.valueOf(LocalDate.now()) : Biz.date(body, "shipDate", "发货日期");
        if (shipDate.toLocalDate().isAfter(LocalDate.now().plusDays(7))) throw new BizException("发货日期不能晚于今天 7 天以后");
        if (shipDate.toLocalDate().isBefore(LocalDate.now().minusDays(60))) throw new BizException("发货日期早于 60 天前，请检查是否填错");
        boolean review = biz.needApproval("SHIP", null);
        String no = docNos.next("SH");
        long id = biz.insert("INSERT INTO sc_shipment (no,order_id,supplier_id,buyer,warehouse_id,ship_method,carrier_name,tracking_no,ship_date,remark,status,created_by,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                no, orderId, sid, o.get("buyer"), o.get("warehouse_id"), method, Biz.str(body, "carrierName"), trackingNo, shipDate, Biz.text(body, "remark", "备注", 300),
                review ? "PENDING_REVIEW" : "REVIEWED", Biz.user(), Biz.now());
        biz.jdbc.update("INSERT INTO sc_shipment_item (shipment_id,order_item_id,sku_id,qty) VALUES (?,?,?,?)", id, item.get("id"), item.get("sku_id"), qty);
        biz.jdbc.update("UPDATE sc_order_item SET shipped_qty=shipped_qty+? WHERE id=?", qty, item.get("id"));
        refreshShipStatus(orderId);
        if (review) {
            biz.notifyRole("WH_ADMIN", false, "新发货申请待审核：" + no, "订单 " + o.get("no") + "，发货 " + qty.stripTrailingZeros().toPlainString() + "，物流方式 " + method, "SHIPMENT", id, no);
        } else {
            biz.notifyRole("WH_ADMIN", false, "发货已就绪待发运：" + no, "订单 " + o.get("no") + "，请生成物流单", "SHIPMENT", id, no);
        }
        return id;
    }

    /** 供应商撤销还没通过审核（或被驳回）的发货申请，已占用的发货数量释放回订单 */
    @Transactional
    public void cancelShipment(long id) {
        Map<String, Object> s = shipment(id);
        Long sid = biz.supplierScope();
        if (sid != null && sid.longValue() != ((Number) s.get("supplier_id")).longValue()) throw new BizException(403, "只能操作自己的发货单");
        if (!List.of("PENDING_REVIEW", "REVIEW_REJECTED").contains(s.get("status"))) throw new BizException("已通过审核的发货单不能撤销，请联系仓储物流管理员");
        if ("PENDING_REVIEW".equals(s.get("status"))) release(s);   // 被驳回时审核那一步已经释放过
        biz.jdbc.update("UPDATE sc_shipment SET status='CANCELLED', updated_at=? WHERE id=?", Biz.now(), id);
    }

    // ------------------------------------------------------------------ 仓储物流：审核、调度、在途、收货

    @Transactional
    public void review(long id, boolean pass, String comment) {
        Map<String, Object> s = shipment(id);
        if (!"PENDING_REVIEW".equals(s.get("status"))) throw new BizException("该发货单当前不是待审核状态");
        if (!pass && (comment == null || comment.isBlank())) throw new BizException("驳回必须填写原因");
        biz.jdbc.update("UPDATE sc_shipment SET status=?, review_comment=?, reviewer=?, reviewed_at=?, updated_at=? WHERE id=?",
                pass ? "REVIEWED" : "REVIEW_REJECTED", comment == null || comment.isBlank() ? null : comment.strip(), Biz.user(), Biz.now(), Biz.now(), id);
        String no = (String) s.get("no");
        if (pass) {
            biz.notifySupplier(((Number) s.get("supplier_id")).longValue(), false, "发货申请已通过：" + no, "仓储物流管理员审核通过，将安排物流发运", "SHIPMENT", id, no);
        } else {
            release(s);
            biz.notifySupplier(((Number) s.get("supplier_id")).longValue(), true, "发货申请被驳回：" + no, "原因：" + comment.strip() + "。请修改后重新提交发货申请", "SHIPMENT", id, no);
        }
    }

    /** 生成物流单并发运 */
    @Transactional
    public void dispatch(long id, Map<String, Object> body) {
        Map<String, Object> s = shipment(id);
        if (!"REVIEWED".equals(s.get("status"))) throw new BizException("只有已通过审核的发货单才能生成物流单");
        String carrier = Biz.str(body, "carrier");
        if (carrier == null) throw new BizException("请填写承运商");
        java.sql.Date plan = Biz.str(body, "planArriveDate") == null ? null : Biz.dateAhead(body, "planArriveDate", "预计到达日期");
        String no = docNos.next("LG");
        long lid = biz.insert("INSERT INTO sc_logistics (no,shipment_id,carrier,vehicle_no,driver,driver_phone,plan_arrive_date,status,dispatched_at,created_by,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                no, id, carrier, Biz.str(body, "vehicleNo"), Biz.str(body, "driver"), Biz.str(body, "driverPhone"), plan, "IN_TRANSIT", Biz.now(), Biz.user(), Biz.now());
        biz.jdbc.update("UPDATE sc_shipment SET status='IN_TRANSIT', logistics_id=?, updated_at=? WHERE id=?", lid, Biz.now(), id);
        track(id, "DISPATCH", Biz.str(body, "location"), "物流单 " + no + " 已发运，承运商 " + carrier + (Biz.str(body, "vehicleNo") == null ? "" : "，车辆 " + Biz.str(body, "vehicleNo")));
        String sn = (String) s.get("no");
        biz.notifyUser((String) s.get("buyer"), false, "货物已发运：" + sn, "承运商 " + carrier + (plan == null ? "" : "，预计 " + plan + " 到达") + "，可在「物流追踪」查看", "SHIPMENT", id, sn);
        biz.notifySupplier(((Number) s.get("supplier_id")).longValue(), false, "货物已发运：" + sn, "物流单 " + no, "SHIPMENT", id, sn);
    }

    /** 添加在途节点；延迟节点必须写原因，并通知采购方和供应商 */
    @Transactional
    public void addTrack(long id, Map<String, Object> body) {
        Map<String, Object> s = shipment(id);
        if (!"IN_TRANSIT".equals(s.get("status"))) throw new BizException("只有运输中的发货单才能添加在途节点");
        String type = Biz.str(body, "nodeType");
        if (type == null || !List.of("TRANSIT", "DELAY").contains(type)) throw new BizException("请选择节点类型");
        String note = Biz.text(body, "note", "说明", 300);
        if ("DELAY".equals(type)) {
            if (note == null) throw new BizException("延迟必须填写原因");
            biz.jdbc.update("UPDATE sc_logistics SET delay_reason=? WHERE id=?", note, s.get("logistics_id"));
            String sn = (String) s.get("no");
            biz.notifyUser((String) s.get("buyer"), true, "物流延迟：" + sn, "原因：" + note, "SHIPMENT", id, sn);
            biz.notifySupplier(((Number) s.get("supplier_id")).longValue(), true, "物流延迟：" + sn, "原因：" + note, "SHIPMENT", id, sn);
        }
        track(id, type, Biz.str(body, "location"), note);
    }

    @Transactional
    public void arrive(long id) {
        Map<String, Object> s = shipment(id);
        if (!"IN_TRANSIT".equals(s.get("status"))) throw new BizException("只有运输中的发货单才能登记到达");
        biz.jdbc.update("UPDATE sc_shipment SET status='ARRIVED', arrived_at=?, updated_at=? WHERE id=?", Biz.now(), Biz.now(), id);
        biz.jdbc.update("UPDATE sc_logistics SET status='ARRIVED' WHERE id=?", s.get("logistics_id"));
        track(id, "ARRIVE", null, "货物已到达收货仓库");
    }

    /** 收货确认：核对实收数量，自动生成入库单、增加库存、更新订单，并通知采购方验收；实收少于发货时记异常并释放差额 */
    @Transactional
    public void receive(long id, Map<String, Object> body) {
        Map<String, Object> s = shipment(id);
        if (!List.of("IN_TRANSIT", "ARRIVED").contains(s.get("status"))) throw new BizException("该发货单当前不能收货确认");
        Map<String, Object> si = biz.one("SELECT * FROM sc_shipment_item WHERE shipment_id=? ORDER BY id LIMIT 1", "发货单没有明细", id);
        BigDecimal shipQty = (BigDecimal) si.get("qty");
        BigDecimal recv = Biz.decZero(body, "receivedQty", "实收数量");   // 0 表示整批没收到（丢失、拒收），只登记差异，不入库
        if (recv.compareTo(shipQty) > 0) throw new BizException("实收数量不能超过发货数量 " + shipQty.stripTrailingZeros().toPlainString());
        String batch = Biz.text(body, "batchNo", "批次号", 40) != null ? Biz.text(body, "batchNo", "批次号", 40) : "B" + java.time.format.DateTimeFormatter.BASIC_ISO_DATE.format(LocalDate.now());
        long loc = Biz.str(body, "locationId") == null ? 0 : Biz.lng(body, "locationId", "库位");
        long wh = ((Number) s.get("warehouse_id")).longValue(), sku = ((Number) si.get("sku_id")).longValue(), orderId = ((Number) s.get("order_id")).longValue();
        if (loc != 0) biz.one("SELECT id FROM bd_location WHERE id=? AND warehouse_id=? AND deleted=0", "库位不属于该收货仓库", loc, wh);
        String ino = recv.signum() > 0 ? docNos.next("IN") : null;
        if (ino != null) {
        long inId = biz.insert("INSERT INTO sc_inbound (no,warehouse_id,type,shipment_id,order_id,supplier_id,remark,created_by,created_at) VALUES (?,?,?,?,?,?,?,?,?)",
                ino, wh, "PURCHASE", id, orderId, s.get("supplier_id"), Biz.text(body, "remark", "备注", 300), Biz.user(), Biz.now());
        biz.jdbc.update("INSERT INTO sc_inbound_item (inbound_id,sku_id,qty,batch_no,location_id) VALUES (?,?,?,?,?)", inId, sku, recv, batch, loc == 0 ? null : loc);
        stock.change(wh, sku, batch, loc, recv, "INBOUND", "INBOUND", ino, "采购入库 " + s.get("no"));
        }
        biz.jdbc.update("UPDATE sc_shipment_item SET received_qty=?, batch_no=? WHERE id=?", recv, batch, si.get("id"));
        biz.jdbc.update("UPDATE sc_order_item SET received_qty=received_qty+? WHERE id=?", recv, si.get("order_item_id"));
        biz.jdbc.update("UPDATE sc_shipment SET status='SIGNED', signed_at=?, signed_by=?, updated_at=? WHERE id=?", Biz.now(), Biz.user(), Biz.now(), id);
        biz.jdbc.update("UPDATE sc_logistics SET status='SIGNED' WHERE id=?", s.get("logistics_id"));
        track(id, "SIGN", null, "收货确认，实收 " + recv.stripTrailingZeros().toPlainString() + (ino == null ? "，未入库" : "，入库单 " + ino));
        BigDecimal lack = shipQty.subtract(recv);
        String sn = (String) s.get("no");
        if (lack.signum() > 0) {
            biz.jdbc.update("UPDATE sc_order_item SET shipped_qty=shipped_qty-? WHERE id=?", lack, si.get("order_item_id"));   // 差额释放，供应商可以补发
            newException("INVENTORY_DIFF", id, orderId, "发货 " + shipQty.stripTrailingZeros().toPlainString() + "，实收 " + recv.stripTrailingZeros().toPlainString() + "，少收 " + lack.stripTrailingZeros().toPlainString() + "，请与供应商核实补发");
            biz.notifySupplier(((Number) s.get("supplier_id")).longValue(), true, "收货数量差异：" + sn, "少收 " + lack.stripTrailingZeros().toPlainString() + "，请核实并补发", "SHIPMENT", id, sn);
        }
        refreshReceiveStatus(orderId);
        if (ino != null) biz.notifyUser((String) s.get("buyer"), false, "货物已签收入库，请验收：" + sn, "实收 " + recv.stripTrailingZeros().toPlainString() + "，请到「收货验收」登记验收结果", "SHIPMENT", id, sn);
    }

    // ------------------------------------------------------------------ 异常

    public String newException(String type, Long shipmentId, Long orderId, String desc) {
        String no = docNos.next("EX");
        biz.insert("INSERT INTO sc_exception (no,exc_type,shipment_id,order_id,description,status,created_by,created_at) VALUES (?,?,?,?,?,?,?,?)",
                no, type, shipmentId, orderId, desc, "OPEN", Biz.user(), Biz.now());
        return no;
    }

    // ------------------------------------------------------------------ 内部

    private Map<String, Object> shipment(long id) {
        return biz.one("SELECT * FROM sc_shipment WHERE id=? AND deleted=0 FOR UPDATE", "发货单不存在", id);
    }

    private void track(long shipmentId, String type, String location, String note) {
        biz.jdbc.update("INSERT INTO sc_track (shipment_id,node_type,location,note,created_by,created_at) VALUES (?,?,?,?,?,?)", shipmentId, type, location, note, Biz.user(), Biz.now());
    }

    /** 释放发货单占用的订单数量 */
    private void release(Map<String, Object> s) {
        for (Map<String, Object> i : biz.jdbc.queryForList("SELECT order_item_id, qty FROM sc_shipment_item WHERE shipment_id=?", s.get("id"))) {
            biz.jdbc.update("UPDATE sc_order_item SET shipped_qty=GREATEST(shipped_qty-?,0) WHERE id=?", i.get("qty"), i.get("order_item_id"));
        }
        refreshShipStatus(((Number) s.get("order_id")).longValue());
    }

    private void refreshShipStatus(long orderId) {
        Map<String, Object> t = biz.jdbc.queryForMap("SELECT COALESCE(SUM(qty),0) q, COALESCE(SUM(shipped_qty),0) s FROM sc_order_item WHERE order_id=?", orderId);
        BigDecimal q = (BigDecimal) t.get("q"), sh = (BigDecimal) t.get("s");
        String st = sh.compareTo(q) >= 0 ? "SHIPPED" : sh.signum() > 0 ? "PARTIAL_SHIPPED" : "IN_PRODUCTION";
        biz.jdbc.update("UPDATE sc_order SET status=?, updated_at=? WHERE id=? AND status IN ('IN_PRODUCTION','PARTIAL_SHIPPED','SHIPPED')", st, Biz.now(), orderId);
        biz.jdbc.update("UPDATE sc_order SET status='IN_PRODUCTION', updated_at=? WHERE id=? AND status='CONFIRMED' AND ?>0", Biz.now(), orderId, sh);
    }

    private void refreshReceiveStatus(long orderId) {
        Map<String, Object> t = biz.jdbc.queryForMap("SELECT COALESCE(SUM(qty),0) q, COALESCE(SUM(received_qty),0) r FROM sc_order_item WHERE order_id=?", orderId);
        BigDecimal q = (BigDecimal) t.get("q"), r = (BigDecimal) t.get("r");
        String st = r.compareTo(q) >= 0 ? "RECEIVED" : "PARTIAL_RECEIVED";
        biz.jdbc.update("UPDATE sc_order SET status=?, updated_at=? WHERE id=? AND status IN ('IN_PRODUCTION','PARTIAL_SHIPPED','SHIPPED','PARTIAL_RECEIVED')", st, Biz.now(), orderId);
    }
}
