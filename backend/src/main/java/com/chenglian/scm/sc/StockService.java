package com.chenglian.scm.sc;

import com.chenglian.scm.common.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** 库存：按「仓库 + 物料 + 批次 + 库位」记账，每次变动写流水，并检查库存上下限预警 */
@Service
@RequiredArgsConstructor
public class StockService {

    private final Biz biz;

    /** 增减库存；delta 为负数时库存不足会报错 */
    @Transactional
    public void change(long wh, long sku, String batch, long loc, BigDecimal delta, String txnType, String refType, String refNo, String remark) {
        if (delta.signum() == 0) return;
        String b = batch == null ? "" : batch;
        if (delta.signum() > 0) {
            biz.jdbc.update("INSERT INTO sc_stock (warehouse_id,sku_id,batch_no,location_id,qty,updated_at) VALUES (?,?,?,?,?,?) "
                    + "ON DUPLICATE KEY UPDATE qty=qty+VALUES(qty), updated_at=VALUES(updated_at)", wh, sku, b, loc, delta, Biz.now());
        } else {
            int n = biz.jdbc.update("UPDATE sc_stock SET qty=qty+?, updated_at=? WHERE warehouse_id=? AND sku_id=? AND batch_no=? AND location_id=? AND qty+?>=0",
                    delta, Biz.now(), wh, sku, b, loc, delta);
            if (n == 0) throw new BizException("库存不足：" + skuName(sku) + " 在该仓库该批次下不够扣减 " + delta.negate().stripTrailingZeros().toPlainString());
        }
        BigDecimal bal = biz.jdbc.queryForObject("SELECT COALESCE(SUM(qty),0) FROM sc_stock WHERE warehouse_id=? AND sku_id=?", BigDecimal.class, wh, sku);
        biz.jdbc.update("INSERT INTO sc_stock_txn (warehouse_id,sku_id,batch_no,location_id,txn_type,qty,balance,ref_type,ref_no,remark,created_by,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                wh, sku, b, loc, txnType, delta, bal, refType, refNo, remark, Biz.user(), Biz.now());
        checkLimit(wh, sku, bal);
    }

    /** 出库扣减：指定批次就扣该批次，否则按入库先后（先进先出）依次扣；库存总量不够时直接提示 */
    @Transactional
    public void deduct(long wh, long sku, BigDecimal qty, String batch, String txnType, String refType, String refNo, String remark) {
        List<Map<String, Object>> rows = batch != null && !batch.isBlank()
                ? biz.jdbc.queryForList("SELECT batch_no, location_id, qty FROM sc_stock WHERE warehouse_id=? AND sku_id=? AND batch_no=? AND qty>0 ORDER BY id FOR UPDATE", wh, sku, batch.strip())
                : biz.jdbc.queryForList("SELECT batch_no, location_id, qty FROM sc_stock WHERE warehouse_id=? AND sku_id=? AND qty>0 ORDER BY id FOR UPDATE", wh, sku);
        BigDecimal total = BigDecimal.ZERO;
        for (Map<String, Object> r : rows) total = total.add((BigDecimal) r.get("qty"));
        if (total.compareTo(qty) < 0) {
            throw new BizException("库存不足：" + skuName(sku) + " 当前可用 " + total.stripTrailingZeros().toPlainString() + "，需要 " + qty.stripTrailingZeros().toPlainString()
                    + "。可以通知采购方补货，或改选其他供应商");
        }
        BigDecimal left = qty;
        for (Map<String, Object> r : rows) {
            if (left.signum() <= 0) break;
            BigDecimal have = (BigDecimal) r.get("qty"), take = have.min(left);
            change(wh, sku, (String) r.get("batch_no"), ((Number) r.get("location_id")).longValue(), take.negate(), txnType, refType, refNo, remark);
            left = left.subtract(take);
        }
    }

    private String skuName(long sku) {
        List<String> n = biz.jdbc.queryForList("SELECT CONCAT(p.name,IFNULL(CONCAT(' ',k.spec),'')) FROM bd_sku k JOIN bd_spu p ON p.id=k.spu_id WHERE k.id=?", String.class, sku);
        return n.isEmpty() ? "物料" : n.get(0);
    }

    /** 库存低于下限、高于上限时通知仓储物流管理员 */
    private void checkLimit(long wh, long sku, BigDecimal bal) {
        List<Map<String, Object>> l = biz.jdbc.queryForList("SELECT min_qty, max_qty FROM sc_stock_limit WHERE warehouse_id=? AND sku_id=? AND deleted=0", wh, sku);
        if (l.isEmpty()) return;
        BigDecimal min = (BigDecimal) l.get(0).get("min_qty"), max = (BigDecimal) l.get(0).get("max_qty");
        String wn = biz.jdbc.queryForObject("SELECT name FROM bd_warehouse WHERE id=?", String.class, wh);
        if (min != null && bal.compareTo(min) < 0) {
            biz.notifyRole("WH_ADMIN", true, "库存低于下限：" + skuName(sku), wn + " 当前库存 " + bal.stripTrailingZeros().toPlainString() + "，下限 " + min.stripTrailingZeros().toPlainString() + "，请提醒采购方补货", null, null, null);
        } else if (max != null && bal.compareTo(max) > 0) {
            biz.notifyRole("WH_ADMIN", true, "库存高于上限：" + skuName(sku), wn + " 当前库存 " + bal.stripTrailingZeros().toPlainString() + "，上限 " + max.stripTrailingZeros().toPlainString(), null, null, null);
        }
    }
}
