package com.scm.service;

import com.scm.security.SessionUser;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * 批量批准（不做批量驳回）。本类刻意不加事务：每条记录调用原来的审批方法，各自独立事务，
 * 因此原有的权限检查、状态检查和库存校验逐条执行，一条失败不影响其他条。
 */
@Service
public class BatchApprovalService {
  public static final int MAX = 20;
  private final ScmService svc;
  private final MasterDataChangeService changes;
  private final JdbcTemplate db;
  private final AuditLogger audit;

  public BatchApprovalService(ScmService svc, MasterDataChangeService changes, JdbcTemplate db, AuditLogger audit) { this.svc = svc; this.changes = changes; this.db = db; this.audit = audit; }

  private Set<Long> clean(List<?> raw) {
    if (raw == null || raw.isEmpty()) throw new IllegalArgumentException("请先勾选要批准的记录");
    Set<Long> ids = new LinkedHashSet<>();
    for (Object o : raw) ids.add(Long.valueOf(String.valueOf(o)));
    if (ids.size() > MAX) throw new IllegalArgumentException("一次最多批量批准 " + MAX + " 条，本次选中了 " + ids.size() + " 条");
    return ids;
  }

  public Map<String, Object> approveOrders(SessionUser actor, List<?> rawIds) {
    Set<Long> ids = clean(rawIds);
    List<Map<String, Object>> failed = new ArrayList<>();
    int ok = 0;
    for (long id : ids) {
      String no = orderNo(id);
      try { svc.approve(actor, id, true, "批量批准"); ok++; }
      catch (Exception e) {
        String reason = reason(e);
        failed.add(Map.of("no", no, "reason", reason));
        audit.log(actor.id(), "BATCH_APPROVE", "ORDER", id, who(actor) + "批量批准订单「" + no + "」失败：" + reason);
      }
    }
    audit.log(actor.id(), "BATCH_APPROVE", "ORDER", 0, who(actor) + "批量批准订单共 " + ids.size() + " 条：成功 " + ok + " 条，失败 " + failed.size() + " 条");
    return result(ids.size(), ok, failed);
  }

  public Map<String, Object> approveChanges(SessionUser actor, List<?> rawIds) {
    Set<Long> ids = clean(rawIds);
    List<Map<String, Object>> failed = new ArrayList<>();
    int ok = 0;
    for (long id : ids) {
      String no = requestNo(id);
      try { changes.review(actor, id, true, "批量批准"); ok++; }
      catch (Exception e) {
        String reason = reason(e);
        failed.add(Map.of("no", no, "reason", reason));
        audit.log(actor.id(), "BATCH_APPROVE", "MASTER_CHANGE", id, who(actor) + "批量批准资料申请「" + no + "」失败：" + reason);
      }
    }
    audit.log(actor.id(), "BATCH_APPROVE", "MASTER_CHANGE", 0, who(actor) + "批量批准资料申请共 " + ids.size() + " 条：成功 " + ok + " 条，失败 " + failed.size() + " 条");
    return result(ids.size(), ok, failed);
  }

  private Map<String, Object> result(int total, int ok, List<Map<String, Object>> failed) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("total", total); out.put("success", ok); out.put("failedCount", failed.size()); out.put("failed", failed);
    return out;
  }
  private static String reason(Exception e) { String m = e.getMessage(); return m == null || m.isBlank() ? (e instanceof org.springframework.security.access.AccessDeniedException ? "没有批准权限" : "处理失败") : (m.equals("forbidden") ? "没有批准权限" : m); }
  private String orderNo(long id) { List<String> r = db.queryForList("SELECT order_no FROM biz_order WHERE id=?", String.class, id); return r.isEmpty() ? "编号 " + id : r.get(0); }
  private String requestNo(long id) { List<String> r = db.queryForList("SELECT request_no FROM master_data_change_request WHERE id=?", String.class, id); return r.isEmpty() ? "编号 " + id : r.get(0); }
  private static String who(SessionUser a) { return AuditLogger.roleLabel(a.role()) + (a.realName() == null || a.realName().isBlank() ? a.username() : a.realName()); }
}
