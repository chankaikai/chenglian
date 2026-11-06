package com.scm.service;

import com.scm.security.SessionUser;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

/** 库存流水溯源：把一次入库（或出库）追到它的订单、申请人、审批人、审批意见、供应商、规格、批发价、批次和验货结果。 */
@Service
public class TraceService {
  private final JdbcTemplate db;
  private final PermissionService permissions;
  private final OrgScope org;
  public TraceService(JdbcTemplate db, PermissionService permissions, OrgScope org) { this.db = db; this.permissions = permissions; this.org = org; }

  public List<Map<String, Object>> trace(SessionUser u, Long warehouseId, Long productId, Long partnerId, Long movementId, int limit) {
    boolean ok = false;
    for (String p : List.of("inventory:view", "inventory:movement", "product:view", "partner:view", "dashboard:view")) if (permissions.has(u, p)) { ok = true; break; }
    if (!ok) throw new AccessDeniedException("forbidden");
    StringBuilder where = new StringBuilder(" WHERE 1=1");
    List<Object> args = new ArrayList<>();
    if (movementId != null) { where.append(" AND m.id=?"); args.add(movementId); } else where.append(" AND m.movement_type='IN'");
    if (warehouseId != null) { where.append(" AND m.warehouse_id=?"); args.add(warehouseId); }
    if (productId != null) { where.append(" AND m.product_id=?"); args.add(productId); }
    if (partnerId != null) { where.append(" AND o.partner_id=?"); args.add(partnerId); }
    where.append(org.filterSql(u, "p.dept_id")).append(org.warehouseFilterSql(u, "w.dept_id"));
    int n = Math.min(Math.max(limit, 1), 100);
    List<Map<String, Object>> rows = db.queryForList(
        "SELECT m.id movement_id,m.movement_no,m.movement_type,ABS(m.quantity) quantity,m.created_at occurred_at,m.remark movement_remark,m.warehouse_id,w.name warehouse_name,"
            + "p.id product_id,p.code product_code,p.name product_name,p.unit,p.spec,p.category,"
            + "b.batch_no,b.expire_date,o.id order_id,o.order_no,o.order_type,o.created_at order_created_at,o.approved_at,"
            + "COALESCE(cu.real_name,cu.username) applicant_name,COALESCE(au.real_name,au.username) approver_name,"
            + "(SELECT a.comment FROM approval_record a WHERE a.order_id=o.id ORDER BY a.id DESC LIMIT 1) approval_comment,"
            + "pa.id partner_id,pa.name partner_name,oi.unit_price unit_price,COALESCE(ou.real_name,ou.username) operator_name "
            + "FROM stock_movement m JOIN product p ON p.id=m.product_id JOIN warehouse w ON w.id=m.warehouse_id "
            + "LEFT JOIN inventory_batch b ON b.id=m.batch_id LEFT JOIN biz_order o ON o.id=m.ref_order_id "
            + "LEFT JOIN partner pa ON pa.id=o.partner_id LEFT JOIN order_item oi ON oi.order_id=o.id AND oi.product_id=m.product_id "
            + "LEFT JOIN sys_user cu ON cu.id=o.created_by LEFT JOIN sys_user au ON au.id=o.approved_by LEFT JOIN sys_user ou ON ou.id=m.operator_id"
            + where + " ORDER BY m.created_at DESC,m.id DESC LIMIT " + n, args.toArray());
    for (Map<String, Object> r : rows) {
      Object oid = r.get("order_id");
      BigDecimal rejected = BigDecimal.ZERO; String reasons = "";
      if (oid != null && "PURCHASE".equals(r.get("order_type"))) {
        List<Map<String, Object>> rr = db.queryForList("SELECT quantity,reason FROM purchase_return WHERE order_id=? AND product_id=?", oid, r.get("product_id"));
        List<String> rs = new ArrayList<>();
        for (Map<String, Object> x : rr) { rejected = rejected.add((BigDecimal) x.get("quantity")); rs.add(String.valueOf(x.get("reason"))); }
        reasons = String.join("；", rs);
      }
      r.put("rejected_qty", rejected);
      r.put("condition_text", oid == null ? "无订单记录（期初或调整入库），未做验货登记"
          : !"PURCHASE".equals(r.get("order_type")) ? "出库商品，无验货信息"
          : rejected.signum() > 0 ? "本批入库为验收合格品；该订单此商品验货时另有 " + rejected.stripTrailingZeros().toPlainString() + " 件不合格已退回（" + reasons + "）"
          : "验收合格，无损伤、无损坏");
      r.put("damaged", rejected.signum() > 0);
    }
    return rows;
  }
}
