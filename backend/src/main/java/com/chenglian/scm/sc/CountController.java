package com.chenglian.scm.sc;

import com.chenglian.scm.common.BizException;
import com.chenglian.scm.common.Result;
import com.chenglian.scm.system.service.DocNoService;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.*;

/** 库存盘点：建单时按仓库当前库存做账面快照 → 录入实盘数量 → 完成盘点时盈亏自动调整库存并登记差异异常 */
@RestController
@RequestMapping("/api/sc/wms")
@RequiredArgsConstructor
public class CountController {

    private final Biz biz;
    private final DocNoService docNos;
    private final StockService stock;
    private final FulfillService fulfill;

    @GetMapping("/counts")
    public Result<Map<String, Object>> counts(@RequestParam Map<String, String> q) {
        List<String> c = new ArrayList<>(List.of("t.deleted=0"));
        List<Object> a = new ArrayList<>();
        Biz.eq(c, a, q, "warehouseId", "t.warehouse_id");
        Biz.eq(c, a, q, "status", "t.status");
        Biz.like(c, a, q.get("keyword"), "t.no", "w.name");
        String sel = "t.*, w.name warehouse_name, (SELECT COUNT(*) FROM sc_count_item i WHERE i.count_id=t.id) item_total, "
                + "(SELECT COUNT(*) FROM sc_count_item i WHERE i.count_id=t.id AND i.actual_qty IS NOT NULL) item_done, "
                + "(SELECT COUNT(*) FROM sc_count_item i WHERE i.count_id=t.id AND i.diff_qty<>0) item_diff";
        return Result.ok(biz.page(sel, "sc_count t JOIN bd_warehouse w ON w.id=t.warehouse_id", c, a, "FIELD(t.status,'COUNTING','DONE'), t.id DESC", q));
    }

    @PostMapping("/counts")
    @Transactional
    public Result<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        long wh = Biz.lng(body, "warehouseId", "仓库");
        biz.one("SELECT id FROM bd_warehouse WHERE id=? AND deleted=0", "仓库不存在", wh);
        if (!biz.jdbc.queryForList("SELECT id FROM sc_count WHERE warehouse_id=? AND status='COUNTING' AND deleted=0", wh).isEmpty()) throw new BizException("该仓库还有未完成的盘点单，请先完成");
        List<Map<String, Object>> rows = biz.jdbc.queryForList("SELECT sku_id, batch_no, location_id, qty FROM sc_stock WHERE warehouse_id=? AND qty<>0 ORDER BY sku_id, batch_no", wh);
        if (rows.isEmpty()) throw new BizException("该仓库当前没有库存，无需盘点");
        String no = docNos.next("PD");
        long id = biz.insert("INSERT INTO sc_count (no,warehouse_id,status,remark,created_by,created_at) VALUES (?,?,?,?,?,?)", no, wh, "COUNTING", Biz.text(body, "remark", "备注", 300), Biz.user(), Biz.now());
        for (Map<String, Object> r : rows) {
            biz.jdbc.update("INSERT INTO sc_count_item (count_id,sku_id,batch_no,location_id,book_qty) VALUES (?,?,?,?,?)", id, r.get("sku_id"), r.get("batch_no"), r.get("location_id"), r.get("qty"));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("no", no);
        return Result.ok(out);
    }

    @GetMapping("/count-items")
    public Result<Map<String, Object>> items(@RequestParam Map<String, String> q) {
        List<String> c = new ArrayList<>();
        List<Object> a = new ArrayList<>();
        Biz.eq(c, a, q, "countId", "t.count_id");
        if ("1".equals(q.get("onlyDiff"))) c.add("t.diff_qty<>0");
        if ("1".equals(q.get("todo"))) c.add("t.actual_qty IS NULL");
        Biz.like(c, a, q.get("keyword"), "p.name", "k.code", "t.batch_no");
        String sel = "t.*, k.code sku_code, p.name spu_name, k.spec, k.unit, l.code location_code, c.status count_status, c.no count_no";
        String from = "sc_count_item t JOIN sc_count c ON c.id=t.count_id JOIN bd_sku k ON k.id=t.sku_id JOIN bd_spu p ON p.id=k.spu_id LEFT JOIN bd_location l ON l.id=t.location_id";
        return Result.ok(biz.page(sel, from, c, a, "t.id", q));
    }

    @PostMapping("/count-items/{id}/actual")
    @Transactional
    public Result<Void> actual(@PathVariable long id, @RequestBody Map<String, Object> body) {
        Map<String, Object> it = biz.one("SELECT i.*, c.status FROM sc_count_item i JOIN sc_count c ON c.id=i.count_id WHERE i.id=?", "盘点明细不存在", id);
        if (!"COUNTING".equals(it.get("status"))) throw new BizException("盘点已完成，不能修改");
        BigDecimal act = Biz.decZero(body, "actualQty", "实盘数量");
        BigDecimal diff = act.subtract((BigDecimal) it.get("book_qty"));
        biz.jdbc.update("UPDATE sc_count_item SET actual_qty=?, diff_qty=?, note=? WHERE id=?", act, diff, Biz.text(body, "note", "备注", 200), id);
        return Result.ok();
    }

    /** 放弃盘点：不调整库存。避免盘点单一直停在「盘点中」，把该仓库后面的盘点都挡住 */
    @PostMapping("/counts/{id}/cancel")
    @Transactional
    public Result<Void> cancel(@PathVariable long id) {
        Map<String, Object> c = biz.one("SELECT * FROM sc_count WHERE id=? AND deleted=0 FOR UPDATE", "盘点单不存在", id);
        if (!"COUNTING".equals(c.get("status"))) throw new BizException("只有盘点中的盘点单才能放弃");
        biz.jdbc.update("UPDATE sc_count SET status='CANCELLED', updated_by=?, updated_at=? WHERE id=?", Biz.user(), Biz.now(), id);
        return Result.ok();
    }

    @PostMapping("/counts/{id}/finish")
    @Transactional
    public Result<Map<String, Object>> finish(@PathVariable long id) {
        Map<String, Object> c = biz.one("SELECT * FROM sc_count WHERE id=? AND deleted=0 FOR UPDATE", "盘点单不存在", id);
        if (!"COUNTING".equals(c.get("status"))) throw new BizException("该盘点单已完成");
        Long left = biz.jdbc.queryForObject("SELECT COUNT(*) FROM sc_count_item WHERE count_id=? AND actual_qty IS NULL", Long.class, id);
        if (left != null && left > 0) throw new BizException("还有 " + left + " 条明细没有录入实盘数量");
        long wh = ((Number) c.get("warehouse_id")).longValue();
        int gain = 0, loss = 0;
        for (Map<String, Object> i : biz.jdbc.queryForList("SELECT * FROM sc_count_item WHERE count_id=? AND diff_qty<>0", id)) {
            long loc = i.get("location_id") == null ? 0 : ((Number) i.get("location_id")).longValue();
            // 按「实盘 − 完成时的当前库存」调整，而不是「实盘 − 建单时的快照」：盘点期间如果有收货、出库，用快照差额会重复加减
            List<BigDecimal> cur = biz.jdbc.queryForList("SELECT qty FROM sc_stock WHERE warehouse_id=? AND sku_id=? AND batch_no=? AND location_id=? FOR UPDATE", BigDecimal.class,
                    wh, i.get("sku_id"), i.get("batch_no") == null ? "" : i.get("batch_no"), loc);
            BigDecimal d = ((BigDecimal) i.get("actual_qty")).subtract(cur.isEmpty() ? BigDecimal.ZERO : cur.get(0));
            if (d.signum() == 0) continue;
            stock.change(wh, ((Number) i.get("sku_id")).longValue(), (String) i.get("batch_no"), loc, d, "COUNT_ADJUST", "COUNT", (String) c.get("no"), d.signum() > 0 ? "盘盈" : "盘亏");
            if (d.signum() > 0) gain++;
            else loss++;
        }
        if (gain + loss > 0) fulfill.newException("INVENTORY_DIFF", null, null, "盘点 " + c.get("no") + " 盘盈 " + gain + " 项、盘亏 " + loss + " 项，已按实盘数量调整库存");
        biz.jdbc.update("UPDATE sc_count SET status='DONE', finished_by=?, finished_at=?, updated_at=? WHERE id=?", Biz.user(), Biz.now(), Biz.now(), id);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("gain", gain);
        out.put("loss", loss);
        return Result.ok(out);
    }
}
