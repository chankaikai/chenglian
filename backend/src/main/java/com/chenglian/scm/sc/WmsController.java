package com.chenglian.scm.sc;

import com.chenglian.scm.common.BizException;
import com.chenglian.scm.common.Result;
import com.chenglian.scm.system.service.DocNoService;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.*;

/** 仓储物流管理员：发货审核与物流调度、在途跟踪、收货确认、入库/出库/库存、异常处理 */
@RestController
@RequestMapping("/api/sc/wms")
@RequiredArgsConstructor
public class WmsController {

    private final Biz biz;
    private final FulfillService fulfill;
    private final StockService stock;
    private final DocNoService docNos;
    private final MasterEntities ents;
    private final TableCrud crud;

    // ---------------- 发货与物流 ----------------

    static final String SHIP_SELECT = "t.*, o.no order_no, s.name supplier_name, w.name warehouse_name, p.name spu_name, k.spec, k.unit, i.qty ship_qty, i.received_qty, "
            + "l.no logistics_no, l.carrier, l.vehicle_no, l.plan_arrive_date, l.delay_reason";
    static final String SHIP_FROM = "sc_shipment t JOIN sc_order o ON o.id=t.order_id JOIN bd_supplier s ON s.id=t.supplier_id JOIN bd_warehouse w ON w.id=t.warehouse_id "
            + "JOIN sc_shipment_item i ON i.shipment_id=t.id JOIN bd_sku k ON k.id=i.sku_id JOIN bd_spu p ON p.id=k.spu_id LEFT JOIN sc_logistics l ON l.id=t.logistics_id";

    @GetMapping("/shipments")
    public Result<Map<String, Object>> shipments(@RequestParam Map<String, String> q) {
        List<String> c = new ArrayList<>(List.of("t.deleted=0", "t.status<>'CANCELLED'"));
        List<Object> a = new ArrayList<>();
        Biz.eq(c, a, q, "status", "t.status");
        Biz.eq(c, a, q, "warehouseId", "t.warehouse_id");
        Biz.like(c, a, q.get("keyword"), "t.no", "o.no", "s.name", "t.tracking_no", "l.no");
        return Result.ok(biz.page(SHIP_SELECT, SHIP_FROM, c, a, "FIELD(t.status,'PENDING_REVIEW','REVIEWED','IN_TRANSIT','ARRIVED','REVIEW_REJECTED','SIGNED'), t.id DESC", q));
    }

    /** 上报异常时可选的发货单（未取消的） */
    @GetMapping("/open-shipments")
    public Result<List<Map<String, Object>>> openShipments() {
        return Result.ok(biz.jdbc.queryForList("SELECT t.id value, CONCAT(t.no,' / ',s.name) label FROM sc_shipment t JOIN bd_supplier s ON s.id=t.supplier_id "
                + "WHERE t.deleted=0 AND t.status NOT IN ('CANCELLED','REVIEW_REJECTED') ORDER BY t.id DESC LIMIT 200"));
    }

    @PostMapping("/shipments/{id}/review")
    public Result<Void> review(@PathVariable long id, @RequestBody Map<String, Object> body) {
        boolean pass = Boolean.TRUE.equals(body.get("pass")) || "true".equals(String.valueOf(body.get("pass")));
        fulfill.review(id, pass, Biz.text(body, "comment", "意见", 300));
        return Result.ok();
    }

    @PostMapping("/shipments/{id}/dispatch")
    public Result<Void> dispatch(@PathVariable long id, @RequestBody Map<String, Object> body) {
        fulfill.dispatch(id, body);
        return Result.ok();
    }

    @PostMapping("/shipments/{id}/track")
    public Result<Void> track(@PathVariable long id, @RequestBody Map<String, Object> body) {
        fulfill.addTrack(id, body);
        return Result.ok();
    }

    @PostMapping("/shipments/{id}/arrive")
    public Result<Void> arrive(@PathVariable long id) {
        fulfill.arrive(id);
        return Result.ok();
    }

    @PostMapping("/shipments/{id}/receive")
    public Result<Void> receive(@PathVariable long id, @RequestBody Map<String, Object> body) {
        fulfill.receive(id, body);
        return Result.ok();
    }

    // ---------------- 入库 ----------------

    @GetMapping("/inbounds")
    public Result<Map<String, Object>> inbounds(@RequestParam Map<String, String> q) {
        List<String> c = new ArrayList<>();
        List<Object> a = new ArrayList<>();
        Biz.eq(c, a, q, "warehouseId", "t.warehouse_id");
        Biz.eq(c, a, q, "type", "t.type");
        Biz.like(c, a, q.get("keyword"), "t.no", "p.name", "i.batch_no");
        String sel = "t.id, t.no, t.type, t.remark, t.created_by, t.created_at, w.name warehouse_name, p.name spu_name, k.spec, k.unit, i.qty, i.batch_no, l.code location_code, s.name supplier_name";
        String from = "sc_inbound t JOIN sc_inbound_item i ON i.inbound_id=t.id JOIN bd_warehouse w ON w.id=t.warehouse_id JOIN bd_sku k ON k.id=i.sku_id JOIN bd_spu p ON p.id=k.spu_id "
                + "LEFT JOIN bd_location l ON l.id=i.location_id LEFT JOIN bd_supplier s ON s.id=t.supplier_id";
        return Result.ok(biz.page(sel, from, c, a, "t.id DESC", q));
    }

    /** 手工其他入库（采购入库由收货确认自动生成） */
    @PostMapping("/inbounds")
    @Transactional
    public Result<Map<String, Object>> otherInbound(@RequestBody Map<String, Object> body) {
        long wh = Biz.lng(body, "warehouseId", "仓库"), sku = Biz.lng(body, "skuId", "物料");
        BigDecimal qty = Biz.dec(body, "qty", "数量");
        String batch = Biz.text(body, "batchNo", "批次号", 40);
        long loc = Biz.str(body, "locationId") == null ? 0 : Biz.lng(body, "locationId", "库位");
        biz.one("SELECT id FROM bd_warehouse WHERE id=? AND deleted=0 AND status='ENABLED'", "仓库不存在或已停用", wh);
        biz.one("SELECT id FROM bd_sku WHERE id=? AND deleted=0", "物料不存在", sku);
        if (loc != 0) biz.one("SELECT id FROM bd_location WHERE id=? AND warehouse_id=? AND deleted=0", "库位不属于所选仓库", loc, wh);
        String no = docNos.next("IN");
        long id = biz.insert("INSERT INTO sc_inbound (no,warehouse_id,type,remark,created_by,created_at) VALUES (?,?,?,?,?,?)", no, wh, "OTHER", Biz.text(body, "remark", "备注", 300), Biz.user(), Biz.now());
        biz.jdbc.update("INSERT INTO sc_inbound_item (inbound_id,sku_id,qty,batch_no,location_id) VALUES (?,?,?,?,?)", id, sku, qty, batch, loc == 0 ? null : loc);
        stock.change(wh, sku, batch, loc, qty, "INBOUND", "INBOUND", no, "其他入库");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("no", no);
        return Result.ok(out);
    }

    // ---------------- 出库 ----------------

    @GetMapping("/outbounds")
    public Result<Map<String, Object>> outbounds(@RequestParam Map<String, String> q) {
        List<String> c = new ArrayList<>();
        List<Object> a = new ArrayList<>();
        Biz.eq(c, a, q, "warehouseId", "t.warehouse_id");
        Biz.eq(c, a, q, "type", "t.type");
        Biz.like(c, a, q.get("keyword"), "t.no", "p.name", "t.ref_no");
        String sel = "t.id, t.no, t.type, t.ref_no, t.reason, t.created_by, t.created_at, w.name warehouse_name, p.name spu_name, k.spec, k.unit, i.qty, i.batch_no, s.name supplier_name";
        String from = "sc_outbound t JOIN sc_outbound_item i ON i.outbound_id=t.id JOIN bd_warehouse w ON w.id=t.warehouse_id JOIN bd_sku k ON k.id=i.sku_id JOIN bd_spu p ON p.id=k.spu_id LEFT JOIN bd_supplier s ON s.id=t.supplier_id";
        return Result.ok(biz.page(sel, from, c, a, "t.id DESC", q));
    }

    /** 手工出库（领用、报废、调拨出等）：不指定批次时先进先出；库存不足直接提示 */
    @PostMapping("/outbounds")
    @Transactional
    public Result<Map<String, Object>> otherOutbound(@RequestBody Map<String, Object> body) {
        long wh = Biz.lng(body, "warehouseId", "仓库"), sku = Biz.lng(body, "skuId", "物料");
        BigDecimal qty = Biz.dec(body, "qty", "数量");
        String reason = Biz.text(body, "reason", "原因", 300);
        if (reason == null) throw new BizException("请填写出库原因");
        biz.one("SELECT id FROM bd_warehouse WHERE id=? AND deleted=0", "仓库不存在", wh);
        String batchNo = Biz.text(body, "batchNo", "批次号", 40);
        String no = docNos.next("OUT");
        stock.deduct(wh, sku, qty, batchNo, "OUTBOUND", "OUTBOUND", no, reason);
        long id = biz.insert("INSERT INTO sc_outbound (no,warehouse_id,type,reason,created_by,created_at) VALUES (?,?,?,?,?,?)", no, wh, "OTHER", reason, Biz.user(), Biz.now());
        biz.jdbc.update("INSERT INTO sc_outbound_item (outbound_id,sku_id,qty,batch_no) VALUES (?,?,?,?)", id, sku, qty, batchNo);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("no", no);
        return Result.ok(out);
    }

    // ---------------- 库存 ----------------

    /** 库存：view=batch 按批次明细；view=sum（默认）按仓库+物料汇总，并带上下限预警状态 */
    @GetMapping("/stock")
    public Result<Map<String, Object>> stockList(@RequestParam Map<String, String> q) {
        List<String> c = new ArrayList<>();
        List<Object> a = new ArrayList<>();
        Biz.eq(c, a, q, "warehouseId", "t.warehouse_id");
        Biz.like(c, a, q.get("keyword"), "p.name", "k.code", "k.spec");
        if ("batch".equals(q.get("view"))) {
            c.add("t.qty<>0");
            Biz.like(c, a, q.get("batch"), "t.batch_no");
            String sel = "t.id, w.name warehouse_name, k.code sku_code, p.name spu_name, k.spec, k.unit, t.batch_no, l.code location_code, t.qty, t.updated_at";
            String from = "sc_stock t JOIN bd_warehouse w ON w.id=t.warehouse_id JOIN bd_sku k ON k.id=t.sku_id JOIN bd_spu p ON p.id=k.spu_id LEFT JOIN bd_location l ON l.id=t.location_id";
            return Result.ok(biz.page(sel, from, c, a, "w.id, k.code, t.id", q));
        }
        String state = q.get("state");
        String sel = "CONCAT(t.warehouse_id,'-',t.sku_id) id, w.name warehouse_name, k.code sku_code, p.name spu_name, k.spec, k.unit, SUM(t.qty) qty, lm.min_qty, lm.max_qty, "
                + "CASE WHEN lm.min_qty IS NOT NULL AND SUM(t.qty)<lm.min_qty THEN 'LOW' WHEN lm.max_qty IS NOT NULL AND SUM(t.qty)>lm.max_qty THEN 'HIGH' ELSE 'OK' END state";
        String from = "sc_stock t JOIN bd_warehouse w ON w.id=t.warehouse_id JOIN bd_sku k ON k.id=t.sku_id JOIN bd_spu p ON p.id=k.spu_id "
                + "LEFT JOIN sc_stock_limit lm ON lm.warehouse_id=t.warehouse_id AND lm.sku_id=t.sku_id AND lm.deleted=0";
        // 汇总视图分页：先取分组，再用 HAVING 过滤预警状态
        String where = c.isEmpty() ? "1=1" : String.join(" AND ", c);
        String having = "LOW".equals(state) || "HIGH".equals(state) ? " HAVING state='" + state + "'" : "";
        long cur = Math.max(1, Long.parseLong(q.getOrDefault("current", "1"))), size = Math.min(200, Math.max(1, Long.parseLong(q.getOrDefault("size", "10"))));
        String grp = " GROUP BY t.warehouse_id, t.sku_id, w.name, k.code, p.name, k.spec, k.unit, lm.min_qty, lm.max_qty";
        Long total = biz.jdbc.queryForObject("SELECT COUNT(*) FROM (SELECT " + sel + " FROM " + from + " WHERE " + where + grp + having + ") x", Long.class, a.toArray());
        List<Object> a2 = new ArrayList<>(a);
        a2.add((cur - 1) * size);
        a2.add(size);
        List<Map<String, Object>> rows = biz.jdbc.queryForList("SELECT " + sel + " FROM " + from + " WHERE " + where + grp + having + " ORDER BY w.id, k.code LIMIT ?,?", a2.toArray());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("records", TableCrud.camelRows(rows));
        out.put("total", total == null ? 0 : total);
        return Result.ok(out);
    }

    @GetMapping("/stock-txns")
    public Result<Map<String, Object>> txns(@RequestParam Map<String, String> q) {
        List<String> c = new ArrayList<>();
        List<Object> a = new ArrayList<>();
        Biz.eq(c, a, q, "warehouseId", "t.warehouse_id");
        Biz.eq(c, a, q, "txnType", "t.txn_type");
        Biz.like(c, a, q.get("keyword"), "p.name", "k.code", "t.ref_no", "t.batch_no");
        String sel = "t.id, w.name warehouse_name, k.code sku_code, p.name spu_name, k.spec, t.batch_no, t.txn_type, t.qty, t.balance, t.ref_no, t.remark, t.created_by, t.created_at";
        String from = "sc_stock_txn t JOIN bd_warehouse w ON w.id=t.warehouse_id JOIN bd_sku k ON k.id=t.sku_id JOIN bd_spu p ON p.id=k.spu_id";
        return Result.ok(biz.page(sel, from, c, a, "t.id DESC", q));
    }

    // ---------------- 库存上下限（表驱动） ----------------

    @GetMapping("/limit")
    public Result<Map<String, Object>> limits(@RequestParam Map<String, String> q) {
        return Result.ok(crud.page(ents.get("stock-limit"), q));
    }

    @PostMapping("/limit")
    public Result<Map<String, Object>> addLimit(@RequestBody Map<String, Object> body) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", crud.create(ents.get("stock-limit"), body));
        return Result.ok(out);
    }

    @PutMapping("/limit/{id}")
    public Result<Void> editLimit(@PathVariable long id, @RequestBody Map<String, Object> body) {
        crud.update(ents.get("stock-limit"), id, body);
        return Result.ok();
    }

    @DeleteMapping("/limit/{id}")
    public Result<Void> delLimit(@PathVariable long id) {
        crud.delete(ents.get("stock-limit"), id);
        return Result.ok();
    }

    // ---------------- 异常处理 ----------------

    @GetMapping("/exceptions")
    public Result<Map<String, Object>> exceptions(@RequestParam Map<String, String> q) {
        List<String> c = new ArrayList<>(List.of("t.deleted=0"));
        List<Object> a = new ArrayList<>();
        Biz.eq(c, a, q, "status", "t.status");
        Biz.eq(c, a, q, "excType", "t.exc_type");
        Biz.like(c, a, q.get("keyword"), "t.no", "t.description", "sh.no", "o.no");
        String sel = "t.*, sh.no shipment_no, o.no order_no";
        String from = "sc_exception t LEFT JOIN sc_shipment sh ON sh.id=t.shipment_id LEFT JOIN sc_order o ON o.id=COALESCE(t.order_id, sh.order_id)";
        return Result.ok(biz.page(sel, from, c, a, "FIELD(t.status,'OPEN','HANDLED'), t.id DESC", q));
    }

    /** 上报异常（货物破损、物流问题等）；可关联发货单 */
    @PostMapping("/exceptions")
    @Transactional
    public Result<Map<String, Object>> reportException(@RequestBody Map<String, Object> body) {
        String type = Biz.str(body, "excType");
        if (type == null || !List.of("LOGISTICS_DELAY", "DAMAGE", "INVENTORY_DIFF", "QUALITY", "OTHER").contains(type)) throw new BizException("请选择异常类型");
        String desc = Biz.text(body, "description", "异常说明", 300);
        if (desc == null) throw new BizException("请填写异常说明");
        Long shipId = Biz.str(body, "shipmentId") == null ? null : Biz.lng(body, "shipmentId", "发货单");
        Long orderId = null;
        if (shipId != null) {
            Map<String, Object> s = biz.one("SELECT order_id, no, buyer, supplier_id FROM sc_shipment WHERE id=? AND deleted=0", "发货单不存在", shipId);
            orderId = ((Number) s.get("order_id")).longValue();
            biz.notifyUser((String) s.get("buyer"), true, "发货异常：" + s.get("no"), desc, "SHIPMENT", shipId, (String) s.get("no"));
            biz.notifySupplier(((Number) s.get("supplier_id")).longValue(), true, "发货异常：" + s.get("no"), desc, "SHIPMENT", shipId, (String) s.get("no"));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("no", fulfill.newException(type, shipId, orderId, desc));
        return Result.ok(out);
    }

    @PostMapping("/exceptions/{id}/handle")
    public Result<Void> handle(@PathVariable long id, @RequestBody Map<String, Object> body) {
        String note = Biz.text(body, "handleNote", "处理说明", 300);
        if (note == null) throw new BizException("请填写处理结果");
        Map<String, Object> e = biz.one("SELECT status FROM sc_exception WHERE id=? AND deleted=0", "异常单不存在", id);
        if (!"OPEN".equals(e.get("status"))) throw new BizException("该异常已处理");
        biz.jdbc.update("UPDATE sc_exception SET status='HANDLED', handle_note=?, handler=?, handled_at=? WHERE id=?", note, Biz.user(), Biz.now(), id);
        return Result.ok();
    }
}
