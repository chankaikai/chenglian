package com.chenglian.scm.sc;

import com.chenglian.scm.common.BizException;
import com.chenglian.scm.common.Result;
import com.chenglian.scm.security.CurrentUser;
import com.chenglian.scm.workflow.WorkflowService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * 通用单据详情：GET /api/sc/common/doc/{type}/{id} → { head:{no,title,status,statusName,tagType,fields:[[标签,值]]}, columns, items, extra:[{title,columns,rows}], approvals }
 * 各业务单据在这里登记一个 builder；权限按单据归属校验（采购方看自己的、供应商看自己的、仓储和管理员看全部）。
 */
@RestController
@RequestMapping("/api/sc/common/doc")
@RequiredArgsConstructor
public class DocController {

    private final Biz biz;
    private final WorkflowService wf;

    /** 状态码 → {中文, 标签颜色}。和前端 utils/dict.js 保持一致 */
    static final Map<String, String[]> ORDER_STATUS = new LinkedHashMap<>();

    static {
        put(ORDER_STATUS, "PENDING_APPROVAL", "审批中", "warning");
        put(ORDER_STATUS, "APPROVAL_REJECTED", "审批驳回", "danger");
        put(ORDER_STATUS, "CREATED", "待供应商接单", "warning");
        put(ORDER_STATUS, "CONFIRMED", "已接单", "");
        put(ORDER_STATUS, "SUPPLIER_REJECTED", "供应商拒单", "danger");
        put(ORDER_STATUS, "IN_PRODUCTION", "生产中", "");
        put(ORDER_STATUS, "PARTIAL_SHIPPED", "部分发货", "");
        put(ORDER_STATUS, "SHIPPED", "已发货", "");
        put(ORDER_STATUS, "PARTIAL_RECEIVED", "部分入库", "");
        put(ORDER_STATUS, "RECEIVED", "已入库待验收", "warning");
        put(ORDER_STATUS, "ACCEPTED", "已验收", "success");
        put(ORDER_STATUS, "CLOSED", "已结算", "success");
        put(ORDER_STATUS, "CANCELLED", "已取消", "info");
    }

    static void put(Map<String, String[]> m, String k, String name, String tag) {
        m.put(k, new String[]{name, tag});
    }

    static final Map<String, String[]> SHIP_STATUS = new LinkedHashMap<>();

    static {
        put(SHIP_STATUS, "PENDING_REVIEW", "待仓储审核", "warning");
        put(SHIP_STATUS, "REVIEW_REJECTED", "审核未通过", "danger");
        put(SHIP_STATUS, "REVIEWED", "已审核待发运", "");
        put(SHIP_STATUS, "IN_TRANSIT", "运输中", "");
        put(SHIP_STATUS, "ARRIVED", "已到达待签收", "warning");
        put(SHIP_STATUS, "SIGNED", "已签收", "success");
        put(SHIP_STATUS, "CANCELLED", "已撤销", "info");
    }

    static final Map<String, String> NODE = Map.of("DISPATCH", "发车", "TRANSIT", "中转", "ARRIVE", "到达", "DELAY", "延迟", "SIGN", "签收");
    static final Map<String, String> METHOD = Map.of("EXPRESS", "快递", "LTL", "零担物流", "FTL", "整车运输", "SELF", "自提", "OTHER", "其他");
    static final Map<String, String> STAGE = Map.of("PREPARING", "备料", "PRODUCING", "生产中", "QC", "质检中", "PACKING", "包装中", "READY", "待发货");

    @GetMapping("/{type}/{id}")
    public Result<Map<String, Object>> doc(@PathVariable String type, @PathVariable long id) {
        Map<String, Object> out;
        switch (type) {
            case "ORDER":
                out = order(id);
                break;
            case "SHIPMENT":
                out = shipment(id);
                break;
            case "ACCEPT":
                out = simple("ACCEPT", id);
                break;
            case "RETURN":
                out = simple("RETURN", id);
                break;
            case "STATEMENT":
                out = simple("STATEMENT", id);
                break;
            case "DEMAND":
                out = demand(id);
                break;
            case "INBOUND":
                out = inbound(id);
                break;
            case "OUTBOUND":
                out = outbound(id);
                break;
            case "COUNT":
                out = count(id);
                break;
            default:
                throw new BizException("暂不支持查看该类型的单据");
        }
        out.put("approvals", wf.history(type, id));
        return Result.ok(out);
    }

    static List<Map<String, Object>> cols(String... pairs) {
        List<Map<String, Object>> l = new ArrayList<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("prop", pairs[i]);
            c.put("label", pairs[i + 1]);
            l.add(c);
        }
        return l;
    }

    static Map<String, Object> head(String no, String title, Map<String, String[]> dict, Object status, Object... kv) {
        Map<String, Object> h = new LinkedHashMap<>();
        h.put("no", no);
        h.put("title", title);
        h.put("status", status);
        String[] d = dict.get(String.valueOf(status));
        h.put("statusName", d == null ? status : d[0]);
        h.put("tagType", d == null ? "info" : d[1]);
        List<List<Object>> f = new ArrayList<>();
        for (int i = 0; i + 1 < kv.length; i += 2) f.add(Arrays.asList(kv[i], kv[i + 1] == null ? "-" : kv[i + 1]));
        h.put("fields", f);
        return h;
    }

    // ---------------- 流程进度条 与 “该找谁” ----------------

    /** state：run 进行中 / done 已完成 / fail 在该步骤终止（驳回、拒单、取消） */
    private static Map<String, Object> flow(List<String> steps, int cur, String state) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("steps", steps);
        m.put("current", cur);
        m.put("state", state);
        return m;
    }

    private static Map<String, Object> owner(String role, String who, String contact, String tip) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("role", role);
        m.put("who", who);
        m.put("contact", contact);
        m.put("tip", tip);
        return m;
    }

    private Map<String, Object> supplierOwner(Object supplierId, Object name, String tip) {
        String contact = null;
        List<Map<String, Object>> l = biz.jdbc.queryForList("SELECT contact, phone FROM bd_supplier WHERE id=?", supplierId);
        if (!l.isEmpty()) {
            Object c = l.get(0).get("contact"), p = l.get(0).get("phone");
            contact = ((c == null ? "" : c + " ") + (p == null ? "" : p)).strip();
            if (contact.isEmpty()) contact = null;
        }
        return owner("供应商", String.valueOf(name), contact, tip);
    }

    private Map<String, Object> buyerOwner(Object buyerName, Object buyerAccount, String tip) {
        return owner("采购方", String.valueOf(buyerName != null ? buyerName : buyerAccount), null, tip);
    }

    /** 仓储管理员没有固定的单据归属人，列出当前可办理的人 */
    private Map<String, Object> whOwner(String tip) {
        List<String> names = biz.jdbc.queryForList("SELECT u.real_name FROM sys_user u JOIN sys_user_role ur ON ur.user_id=u.id JOIN sys_role r ON r.id=ur.role_id "
                + "WHERE (r.code='WH_ADMIN' OR r.base_code='WH_ADMIN') AND u.status=1 AND u.deleted=0 GROUP BY u.real_name ORDER BY MIN(u.id) LIMIT 5", String.class);
        return owner("仓储管理员", names.isEmpty() ? "暂无可用的仓储管理员，请联系系统管理员" : String.join("、", names), null, tip);
    }

    private static final List<String> ORDER_STEPS = List.of("下单", "审批", "供应商接单", "生产发货", "仓储收货", "验收", "结算");
    private static final Map<String, Integer> ORDER_AT = Map.ofEntries(Map.entry("PENDING_APPROVAL", 1), Map.entry("APPROVAL_REJECTED", 1), Map.entry("CREATED", 2),
            Map.entry("SUPPLIER_REJECTED", 2), Map.entry("CONFIRMED", 3), Map.entry("IN_PRODUCTION", 3), Map.entry("PARTIAL_SHIPPED", 3), Map.entry("SHIPPED", 4),
            Map.entry("PARTIAL_RECEIVED", 4), Map.entry("RECEIVED", 5), Map.entry("ACCEPTED", 6), Map.entry("CLOSED", 7), Map.entry("CANCELLED", 0));

    private void orderFlow(Map<String, Object> out, Map<String, Object> o) {
        String st = String.valueOf(o.get("status"));
        int at = ORDER_AT.getOrDefault(st, 0);
        boolean fail = List.of("APPROVAL_REJECTED", "SUPPLIER_REJECTED", "CANCELLED").contains(st);
        out.put("flow", flow(ORDER_STEPS, at, "CLOSED".equals(st) ? "done" : fail ? "fail" : "run"));
        Object sup = o.get("supplier_name"), sid = o.get("supplier_id");
        Map<String, Object> w = switch (st) {
            case "CREATED" -> supplierOwner(sid, sup, "请供应商确认接单或拒单");
            case "CONFIRMED", "IN_PRODUCTION", "PARTIAL_SHIPPED" -> supplierOwner(sid, sup, "请供应商备货并提交发货申请");
            case "SHIPPED", "PARTIAL_RECEIVED" -> whOwner("货物在途或待收，请仓储确认收货入库");
            case "RECEIVED" -> buyerOwner(o.get("buyer_name"), o.get("buyer"), "请采购方验收（合格/不合格数量）");
            case "ACCEPTED" -> buyerOwner(o.get("buyer_name"), o.get("buyer"), "请采购方生成并核对对账单，完成结算");
            case "APPROVAL_REJECTED" -> buyerOwner(o.get("buyer_name"), o.get("buyer"), "审批被驳回，请采购方按意见修改后重新提交");
            case "SUPPLIER_REJECTED" -> buyerOwner(o.get("buyer_name"), o.get("buyer"), "供应商拒单，请采购方重新选择供应商或调整后再下单");
            default -> null;   // PENDING_APPROVAL 由审批待办条显示；已结算、已取消无需再找人
        };
        if (w != null) out.put("owner", w);
    }

    private static final List<String> SHIP_STEPS = List.of("提交", "仓储审核", "发运", "在途", "签收");
    private static final Map<String, Integer> SHIP_AT = Map.of("PENDING_REVIEW", 1, "REVIEW_REJECTED", 1, "REVIEWED", 2, "IN_TRANSIT", 3, "ARRIVED", 4, "SIGNED", 5, "CANCELLED", 0);

    private void shipFlow(Map<String, Object> out, Map<String, Object> s) {
        String st = String.valueOf(s.get("status"));
        boolean fail = List.of("REVIEW_REJECTED", "CANCELLED").contains(st);
        out.put("flow", flow(SHIP_STEPS, SHIP_AT.getOrDefault(st, 0), "SIGNED".equals(st) ? "done" : fail ? "fail" : "run"));
        Map<String, Object> w = switch (st) {
            case "PENDING_REVIEW" -> whOwner("请仓储审核这张发货单");
            case "REVIEWED" -> whOwner("请仓储安排发运（登记承运和车辆）");
            case "IN_TRANSIT" -> whOwner("运输中，请仓储登记在途节点，到货后登记到达");
            case "ARRIVED" -> whOwner("货已到达，请仓储收货确认并入库");
            case "REVIEW_REJECTED" -> supplierOwner(s.get("supplier_id"), s.get("supplier_name"), "审核未通过，请供应商按审核意见修改后重新提交");
            default -> null;
        };
        if (w != null) out.put("owner", w);
    }

    private Map<String, Object> order(long id) {
        Map<String, Object> o = biz.one("SELECT t.*, s.name supplier_name, w.name warehouse_name FROM sc_order t JOIN bd_supplier s ON s.id=t.supplier_id JOIN bd_warehouse w ON w.id=t.warehouse_id WHERE t.id=? AND t.deleted=0", "订单不存在", id);
        checkOrderAccess(o);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("head", head((String) o.get("no"), "采购订单", ORDER_STATUS, o.get("status"),
                "采购方", o.get("buyer_name"), "供应商", o.get("supplier_name"), "收货仓库", o.get("warehouse_name"), "收货地址", o.get("address"),
                "交期", o.get("delivery_date"), "订单金额（元）", o.get("total_amount"), "下单时间", String.valueOf(o.get("created_at")).replace('T', ' '),
                "供应商接单时间", o.get("confirmed_at") == null ? null : String.valueOf(o.get("confirmed_at")).replace('T', ' '),
                "延期预警", Integer.valueOf(1).equals(o.get("delay_warn")) ? "预计完成时间晚于交期" : null,
                "原因说明", o.get("reason"), "备注", o.get("remark")));
        out.put("columns", cols("name", "物料", "spec", "规格", "qty", "数量", "unit", "单位", "price", "单价", "amount", "金额", "shipped", "已发货", "received", "已入库", "accepted", "已验收"));
        out.put("items", TableCrud.camelRows(biz.jdbc.queryForList("SELECT CONCAT(p.code,' ',p.name) name, k.spec, i.qty+0 qty, k.unit, i.price+0 price, i.amount+0 amount, i.shipped_qty+0 shipped, i.received_qty+0 received, i.accepted_qty+0 accepted "
                + "FROM sc_order_item i JOIN bd_sku k ON k.id=i.sku_id JOIN bd_spu p ON p.id=k.spu_id WHERE i.order_id=? ORDER BY i.id", id)));
        List<Map<String, Object>> extra = new ArrayList<>();
        List<Map<String, Object>> fb = biz.jdbc.queryForList("SELECT stage, expect_finish, exception_note, created_by, created_at FROM sc_prod_feedback WHERE order_id=? ORDER BY id DESC", id);
        for (Map<String, Object> r : fb) r.put("stage", STAGE.getOrDefault(String.valueOf(r.get("stage")), String.valueOf(r.get("stage"))));
        Map<String, Object> sec = new LinkedHashMap<>();
        sec.put("title", "生产反馈");
        sec.put("columns", cols("stage", "阶段", "expectFinish", "预计完成", "exceptionNote", "异常说明", "createdBy", "反馈人", "createdAt", "反馈时间"));
        sec.put("rows", TableCrud.camelRows(fb));
        extra.add(sec);
        out.put("extra", extra);
        orderFlow(out, o);
        return out;
    }

    private Map<String, Object> shipment(long id) {
        Map<String, Object> s = biz.one("SELECT t.*, o.no order_no, sp.name supplier_name, w.name warehouse_name, l.no logistics_no, l.carrier, l.vehicle_no, l.driver, l.driver_phone, l.plan_arrive_date, l.delay_reason "
                + "FROM sc_shipment t JOIN sc_order o ON o.id=t.order_id JOIN bd_supplier sp ON sp.id=t.supplier_id JOIN bd_warehouse w ON w.id=t.warehouse_id LEFT JOIN sc_logistics l ON l.id=t.logistics_id WHERE t.id=? AND t.deleted=0", "发货单不存在", id);
        if (!CurrentUser.has("ADMIN", "WH_ADMIN")) {
            boolean ok = false;
            if (CurrentUser.has("BUYER") && Biz.user().equals(s.get("buyer")) && !List.of("PENDING_REVIEW", "REVIEW_REJECTED", "CANCELLED").contains(s.get("status"))) ok = true;
            if (CurrentUser.has("SUPPLIER")) {
                Long sid = biz.supplierScope();
                if (sid != null && sid.longValue() == ((Number) s.get("supplier_id")).longValue()) ok = true;
            }
            if (!ok) throw new BizException(403, "没有权限查看这张单据");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("head", head((String) s.get("no"), "发货单", SHIP_STATUS, s.get("status"),
                "订单号", s.get("order_no"), "供应商", s.get("supplier_name"), "收货仓库", s.get("warehouse_name"), "物流方式", METHOD.getOrDefault(String.valueOf(s.get("ship_method")), String.valueOf(s.get("ship_method"))),
                "供应商填写的承运/单号", (s.get("carrier_name") == null ? "" : s.get("carrier_name") + " ") + (s.get("tracking_no") == null ? "" : s.get("tracking_no")),
                "发货日期", s.get("ship_date"), "物流单号", s.get("logistics_no"), "承运商", s.get("carrier"), "车辆", s.get("vehicle_no"),
                "司机", s.get("driver") == null ? null : s.get("driver") + (s.get("driver_phone") == null ? "" : " " + s.get("driver_phone")),
                "预计到达", s.get("plan_arrive_date"), "延迟原因", s.get("delay_reason"), "审核意见", s.get("review_comment"), "备注", s.get("remark")));
        out.put("columns", cols("name", "物料", "spec", "规格", "qty", "发货数量", "received", "实收数量", "batch", "入库批次"));
        out.put("items", TableCrud.camelRows(biz.jdbc.queryForList("SELECT CONCAT(p.code,' ',p.name) name, k.spec, i.qty+0 qty, i.received_qty+0 received, i.batch_no batch FROM sc_shipment_item i JOIN bd_sku k ON k.id=i.sku_id JOIN bd_spu p ON p.id=k.spu_id WHERE i.shipment_id=? ORDER BY i.id", id)));
        List<Map<String, Object>> tr = biz.jdbc.queryForList("SELECT node_type, location, note, created_by, created_at FROM sc_track WHERE shipment_id=? ORDER BY id", id);
        for (Map<String, Object> r : tr) r.put("node_type", NODE.getOrDefault(String.valueOf(r.get("node_type")), String.valueOf(r.get("node_type"))));
        Map<String, Object> sec = new LinkedHashMap<>();
        sec.put("title", "在途节点");
        sec.put("columns", cols("nodeType", "节点", "location", "地点", "note", "说明", "createdBy", "操作人", "createdAt", "时间"));
        sec.put("rows", TableCrud.camelRows(tr));
        out.put("extra", new ArrayList<>(List.of(sec)));
        out.put("photos", Map.of("type", "SHIPMENT", "id", id));
        shipFlow(out, s);
        return out;
    }

    private static Map<String, String[]> dict(String... kv) {
        Map<String, String[]> m = new HashMap<>();
        for (int i = 0; i + 2 < kv.length + 1 && i + 2 < kv.length; i += 3) m.put(kv[i], new String[]{kv[i + 1], kv[i + 2]});
        return m;
    }

    static final Map<String, String[]> ACC_RESULT = dict("PASS", "合格", "success", "PARTIAL", "部分合格", "warning", "FAIL", "不合格", "danger");
    static final Map<String, String[]> RET_STATUS = dict("PENDING_APPROVAL", "审批中", "warning", "APPROVAL_REJECTED", "审批驳回", "danger", "APPLIED", "待供应商处理", "warning",
            "REISSUING", "补发中", "", "REFUNDING", "退款中", "", "DONE", "已完成", "success", "CANCELLED", "已取消", "info");
    static final Map<String, String[]> STMT_STATUS = dict("PENDING_BUYER", "待采购方核对", "warning", "PENDING_SUPPLIER", "待供应商确认", "warning", "DISPUTED", "供应商有异议", "danger",
            "SUPPLIER_CONFIRMED", "待结算", "", "SETTLED", "已结算", "success");

    /** 验收单、退换货单、对账单：只有表头 + 关联信息，按买方/供应商/管理员/仓储校验权限 */
    private Map<String, Object> simple(String type, long id) {
        String sql;
        if ("ACCEPT".equals(type)) sql = "SELECT t.*, sh.no shipment_no, o.no order_no, s.name supplier_name, p.name spu_name, k.spec, k.unit FROM sc_accept t JOIN sc_shipment sh ON sh.id=t.shipment_id JOIN sc_order o ON o.id=t.order_id JOIN bd_supplier s ON s.id=t.supplier_id JOIN bd_sku k ON k.id=t.sku_id JOIN bd_spu p ON p.id=k.spu_id WHERE t.id=? AND t.deleted=0";
        else if ("RETURN".equals(type)) sql = "SELECT t.*, a.no accept_no, o.no order_no, s.name supplier_name, p.name spu_name, k.spec, k.unit FROM sc_return t JOIN sc_accept a ON a.id=t.accept_id JOIN sc_order o ON o.id=t.order_id JOIN bd_supplier s ON s.id=t.supplier_id JOIN bd_sku k ON k.id=t.sku_id JOIN bd_spu p ON p.id=k.spu_id WHERE t.id=? AND t.deleted=0";
        else sql = "SELECT t.*, a.no accept_no, o.no order_no, s.name supplier_name, p.name spu_name, k.spec, k.unit FROM sc_statement t JOIN sc_accept a ON a.id=t.accept_id JOIN sc_order o ON o.id=t.order_id JOIN bd_supplier s ON s.id=t.supplier_id JOIN bd_sku k ON k.id=a.sku_id JOIN bd_spu p ON p.id=k.spu_id WHERE t.id=? AND t.deleted=0";
        Map<String, Object> r = biz.one(sql, "单据不存在", id);
        boolean ok = CurrentUser.has("ADMIN") || (CurrentUser.has("WH_ADMIN") && "RETURN".equals(type));
        if (!ok && CurrentUser.has("BUYER") && Biz.user().equals(r.get("buyer"))) ok = true;
        if (!ok && CurrentUser.has("SUPPLIER")) {
            Long sid = biz.supplierScope();
            ok = sid != null && sid.longValue() == ((Number) r.get("supplier_id")).longValue() && !List.of("PENDING_APPROVAL", "APPROVAL_REJECTED", "PENDING_BUYER").contains(r.get("status"));
        }
        if (!ok) throw new BizException(403, "没有权限查看这张单据");
        String mat = r.get("spu_name") + (r.get("spec") == null ? "" : " " + r.get("spec"));
        Map<String, Object> out = new LinkedHashMap<>();
        if ("ACCEPT".equals(type)) {
            out.put("head", head((String) r.get("no"), "验收单", ACC_RESULT, r.get("result"), "发货单", r.get("shipment_no"), "订单号", r.get("order_no"), "供应商", r.get("supplier_name"), "物料", mat,
                    "实收数量", r.get("recv_qty"), "合格数量", r.get("accept_qty"), "不合格数量", r.get("reject_qty"), "已申请退换货", r.get("returned_qty"), "备注", r.get("remark"), "验收人", r.get("created_by")));
            out.put("photos", Map.of("type", "ACCEPT", "id", id));
        } else if ("RETURN".equals(type)) {
            out.put("head", head((String) r.get("no"), "退换货单", RET_STATUS, r.get("status"), "验收单", r.get("accept_no"), "订单号", r.get("order_no"), "供应商", r.get("supplier_name"), "物料", mat,
                    "类型", "RETURN".equals(r.get("return_type")) ? "退货" : "换货", "数量", r.get("qty"), "原因", r.get("reason"),
                    "供应商处理方式", r.get("handle_way") == null ? null : "REISSUE".equals(r.get("handle_way")) ? "补发" : "退款", "处理说明", r.get("handle_note"), "退货出库单", r.get("outbound_no")));
        } else {
            out.put("head", head((String) r.get("no"), "对账单", STMT_STATUS, r.get("status"), "订单号", r.get("order_no"), "验收单", r.get("accept_no"), "供应商", r.get("supplier_name"), "物料", mat,
                    "对账数量", r.get("qty"), "对账金额（元）", r.get("amount"), "发票号", r.get("invoice_no"), "发票金额", r.get("invoice_amount"), "异议原因", r.get("dispute_reason")));
        }
        out.put("columns", new ArrayList<>());
        out.put("items", new ArrayList<>());
        out.put("extra", new ArrayList<>());
        if ("RETURN".equals(type)) returnFlow(out, r);
        else if ("STATEMENT".equals(type)) stmtFlow(out, r);
        return out;
    }

    static final Map<String, String[]> DEMAND_STATUS = dict("PENDING_RESPONSE", "待响应", "warning", "QUOTED", "已有报价", "", "CONFIRMED", "已选定报价", "success",
            "ORDERED", "已下单", "success", "WITHDRAWN", "已撤回", "info", "CLOSED", "已关闭", "info");
    static final Map<String, String> QUOTE_STATUS = Map.of("SUBMITTED", "待采购方确认", "SELECTED", "已选定", "REJECTED", "未选中", "WITHDRAWN", "已撤回");
    static final Map<String, String[]> COUNT_STATUS = dict("COUNTING", "盘点中", "warning", "DONE", "已完成", "success", "CANCELLED", "已放弃", "info");
    static final Map<String, String[]> NONE = new HashMap<>();
    static final Map<String, String> INOUT = Map.of("PURCHASE", "采购入库", "OTHER", "其他", "RETURN", "退货出库");

    private static Object ts(Object v) {
        return v == null ? null : String.valueOf(v).replace('T', ' ');
    }

    private static Map<String, Object> section(String title, List<Map<String, Object>> columns, List<Map<String, Object>> rows) {
        Map<String, Object> sec = new LinkedHashMap<>();
        sec.put("title", title);
        sec.put("columns", columns);
        sec.put("rows", TableCrud.camelRows(rows));
        return sec;
    }

    private static Map<String, Object> shell(Map<String, Object> head, List<Map<String, Object>> columns, List<Map<String, Object>> items, List<Map<String, Object>> extra) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("head", head);
        out.put("columns", columns);
        out.put("items", TableCrud.camelRows(items));
        out.put("extra", extra);
        return out;
    }

    private static void requireWarehouseRole() {
        if (!CurrentUser.has("ADMIN", "WH_ADMIN")) throw new BizException(403, "没有权限查看这张单据");
    }

    /** 需求：采购方看自己的；供应商看供货范围内、仍在报价或自己报过价的，且只看到自己的报价；管理员看全部 */
    private Map<String, Object> demand(long id) {
        Map<String, Object> d = biz.one("SELECT t.*, p.name spu_name, k.code sku_code, k.spec, k.unit, w.name warehouse_name FROM sc_demand t JOIN bd_sku k ON k.id=t.sku_id JOIN bd_spu p ON p.id=k.spu_id JOIN bd_warehouse w ON w.id=t.warehouse_id WHERE t.id=? AND t.deleted=0", "需求不存在", id);
        Long sid = null;
        if (!CurrentUser.has("ADMIN")) {
            boolean ok = CurrentUser.has("BUYER") && Biz.user().equals(d.get("buyer"));
            if (!ok && CurrentUser.has("SUPPLIER")) {
                sid = biz.supplierScope();
                if (sid != null) {
                    Integer scope = biz.jdbc.queryForObject("SELECT COUNT(*) FROM bd_sku_supplier WHERE sku_id=? AND supplier_id=? AND deleted=0", Integer.class, d.get("sku_id"), sid);
                    Integer mine = biz.jdbc.queryForObject("SELECT COUNT(*) FROM sc_quote WHERE demand_id=? AND supplier_id=? AND status<>'WITHDRAWN' AND deleted=0", Integer.class, id, sid);
                    boolean open = List.of("PENDING_RESPONSE", "QUOTED").contains(d.get("status"));
                    ok = scope != null && scope > 0 && (open || (mine != null && mine > 0));
                }
            }
            if (!ok) throw new BizException(403, "没有权限查看这张单据");
        }
        Object qty = d.get("qty") == null ? null : ((Number) d.get("qty")).doubleValue() + " " + d.get("unit");
        Map<String, Object> out = shell(head((String) d.get("no"), "采购需求", DEMAND_STATUS, d.get("status"),
                "采购方", d.get("buyer_name"), "物料", d.get("spu_name") + "（" + d.get("sku_code") + "）", "规格", d.get("spec"), "需求数量", qty,
                "期望到货", d.get("expect_date"), "收货仓库", d.get("warehouse_name"), "发布时间", ts(d.get("created_at")), "备注", d.get("remark")),
                new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        String where = "WHERE q.demand_id=? AND q.deleted=0" + (sid != null ? " AND q.supplier_id=" + sid : "");
        List<Map<String, Object>> qs = biz.jdbc.queryForList("SELECT s.name supplier_name, q.price+0 price, q.qty+0 qty, q.earliest_date, q.status, q.remark, q.created_at FROM sc_quote q JOIN bd_supplier s ON s.id=q.supplier_id "
                + where + " ORDER BY q.price, q.id", id);
        for (Map<String, Object> r : qs) {
            r.put("status", QUOTE_STATUS.getOrDefault(String.valueOf(r.get("status")), String.valueOf(r.get("status"))));
            r.put("created_at", ts(r.get("created_at")));
        }
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> extra = (List<Map<String, Object>>) out.get("extra");
        String ds = String.valueOf(d.get("status"));
        int dat = switch (ds) { case "PENDING_RESPONSE", "QUOTED" -> 1; case "CONFIRMED" -> 2; case "ORDERED", "CLOSED" -> 4; default -> 0; };
        out.put("flow", flow(List.of("发布", "供应商报价", "选定报价", "下单"), dat, List.of("ORDERED", "CLOSED").contains(ds) ? "done" : "WITHDRAWN".equals(ds) ? "fail" : "run"));
        if ("PENDING_RESPONSE".equals(ds) && sid != null) {
            out.put("owner", owner("供应商", "你（尚未报价）", null, "请在报价截止前提交你的报价；其他供应商的信息不会显示"));   // 不向供应商暴露竞争对手
        } else if ("PENDING_RESPONSE".equals(ds)) {
            List<String> names = biz.jdbc.queryForList("SELECT DISTINCT s.name FROM bd_sku_supplier ss JOIN bd_supplier s ON s.id=ss.supplier_id WHERE ss.sku_id=? AND ss.deleted=0 AND s.deleted=0 AND s.coop_status='ACTIVE' LIMIT 5", String.class, d.get("sku_id"));
            out.put("owner", owner("供应商", names.isEmpty() ? "该物料暂无合作中的供应商" : String.join("、", names), null, "等待供货范围内的供应商报价"));
        } else if ("QUOTED".equals(ds) || "CONFIRMED".equals(ds)) {
            out.put("owner", buyerOwner(d.get("buyer_name"), d.get("buyer"), "QUOTED".equals(ds) ? "已有报价，请采购方比较后选定" : "报价已选定，请采购方创建订单"));
        }
        extra.add(section(sid != null ? "我的报价" : "供应商报价",
                cols("supplierName", "供应商", "price", "单价", "qty", "可供数量", "earliestDate", "最早交期", "status", "状态", "remark", "备注", "createdAt", "报价时间"), qs));
        return out;
    }

    private Map<String, Object> inbound(long id) {
        requireWarehouseRole();
        Map<String, Object> t = biz.one("SELECT t.*, w.name warehouse_name, s.name supplier_name, o.no order_no, sh.no shipment_no FROM sc_inbound t JOIN bd_warehouse w ON w.id=t.warehouse_id LEFT JOIN bd_supplier s ON s.id=t.supplier_id "
                + "LEFT JOIN sc_order o ON o.id=t.order_id LEFT JOIN sc_shipment sh ON sh.id=t.shipment_id WHERE t.id=?", "入库单不存在", id);
        Map<String, Object> head = head((String) t.get("no"), "入库单", NONE, INOUT.getOrDefault(String.valueOf(t.get("type")), String.valueOf(t.get("type"))),
                "仓库", t.get("warehouse_name"), "供应商", t.get("supplier_name"), "订单号", t.get("order_no"), "发货单", t.get("shipment_no"), "经办人", t.get("created_by"), "入库时间", ts(t.get("created_at")), "备注", t.get("remark"));
        head.put("tagType", "success");
        return shell(head, cols("name", "物料", "spec", "规格", "qty", "数量", "unit", "单位", "batchNo", "批次", "locationCode", "库位"),
                biz.jdbc.queryForList("SELECT CONCAT(p.code,' ',p.name) name, k.spec, i.qty+0 qty, k.unit, i.batch_no, l.code location_code FROM sc_inbound_item i JOIN bd_sku k ON k.id=i.sku_id JOIN bd_spu p ON p.id=k.spu_id LEFT JOIN bd_location l ON l.id=i.location_id WHERE i.inbound_id=? ORDER BY i.id", id),
                new ArrayList<>());
    }

    private Map<String, Object> outbound(long id) {
        requireWarehouseRole();
        Map<String, Object> t = biz.one("SELECT t.*, w.name warehouse_name, s.name supplier_name FROM sc_outbound t JOIN bd_warehouse w ON w.id=t.warehouse_id LEFT JOIN bd_supplier s ON s.id=t.supplier_id WHERE t.id=?", "出库单不存在", id);
        Map<String, Object> head = head((String) t.get("no"), "出库单", NONE, INOUT.getOrDefault(String.valueOf(t.get("type")), String.valueOf(t.get("type"))),
                "仓库", t.get("warehouse_name"), "关联单号", t.get("ref_no"), "供应商", t.get("supplier_name"), "经办人", t.get("created_by"), "出库时间", ts(t.get("created_at")), "原因", t.get("reason"));
        head.put("tagType", "success");
        return shell(head, cols("name", "物料", "spec", "规格", "qty", "数量", "unit", "单位", "batchNo", "批次"),
                biz.jdbc.queryForList("SELECT CONCAT(p.code,' ',p.name) name, k.spec, i.qty+0 qty, k.unit, i.batch_no FROM sc_outbound_item i JOIN bd_sku k ON k.id=i.sku_id JOIN bd_spu p ON p.id=k.spu_id WHERE i.outbound_id=? ORDER BY i.id", id),
                new ArrayList<>());
    }

    private Map<String, Object> count(long id) {
        requireWarehouseRole();
        Map<String, Object> t = biz.one("SELECT t.*, w.name warehouse_name FROM sc_count t JOIN bd_warehouse w ON w.id=t.warehouse_id WHERE t.id=? AND t.deleted=0", "盘点单不存在", id);
        return shell(head((String) t.get("no"), "盘点单", COUNT_STATUS, t.get("status"), "仓库", t.get("warehouse_name"), "创建人", t.get("created_by"), "创建时间", ts(t.get("created_at")),
                "完成人", t.get("finished_by"), "完成时间", ts(t.get("finished_at")), "备注", t.get("remark")),
                cols("name", "物料", "spec", "规格", "batchNo", "批次", "locationCode", "库位", "bookQty", "账面数量", "actualQty", "实盘数量", "diffQty", "盈亏", "note", "备注"),
                biz.jdbc.queryForList("SELECT CONCAT(p.code,' ',p.name) name, k.spec, i.batch_no, l.code location_code, i.book_qty+0 book_qty, i.actual_qty+0 actual_qty, i.diff_qty+0 diff_qty, i.note "
                        + "FROM sc_count_item i JOIN bd_sku k ON k.id=i.sku_id JOIN bd_spu p ON p.id=k.spu_id LEFT JOIN bd_location l ON l.id=i.location_id WHERE i.count_id=? ORDER BY i.id", id),
                new ArrayList<>());
    }

    private static final List<String> RET_STEPS = List.of("申请", "审批", "供应商处理", "仓储出库", "办结");

    private void returnFlow(Map<String, Object> out, Map<String, Object> r) {
        String st = String.valueOf(r.get("status"));
        boolean handled = List.of("REISSUING", "REFUNDING").contains(st);
        int at = switch (st) {
            case "PENDING_APPROVAL", "APPROVAL_REJECTED" -> 1;
            case "APPLIED" -> 2;
            case "REISSUING", "REFUNDING" -> r.get("outbound_no") == null ? 3 : 4;
            case "DONE" -> 5;
            default -> 0;
        };
        boolean fail = List.of("APPROVAL_REJECTED", "CANCELLED").contains(st);
        out.put("flow", flow(RET_STEPS, at, "DONE".equals(st) ? "done" : fail ? "fail" : "run"));
        Map<String, Object> w = null;
        if ("APPLIED".equals(st)) w = supplierOwner(r.get("supplier_id"), r.get("supplier_name"), "请供应商选择补发或退款并说明处理方式");
        else if (handled && r.get("outbound_no") == null) w = whOwner("请仓储办理退货出库");
        else if (handled) w = supplierOwner(r.get("supplier_id"), r.get("supplier_name"), "仓储已出库，请供应商完成补发或退款后办结");
        else if ("APPROVAL_REJECTED".equals(st)) w = buyerOwner(null, r.get("buyer"), "审批被驳回，请采购方修改后重新申请");
        if (w != null) out.put("owner", w);
    }

    private static final List<String> STMT_STEPS = List.of("生成", "采购方核对", "供应商确认", "结算");

    private void stmtFlow(Map<String, Object> out, Map<String, Object> r) {
        String st = String.valueOf(r.get("status"));
        int at = switch (st) {
            case "PENDING_BUYER" -> 1;
            case "PENDING_SUPPLIER", "DISPUTED" -> 2;
            case "SUPPLIER_CONFIRMED" -> 3;
            case "SETTLED" -> 4;
            default -> 0;
        };
        out.put("flow", flow(STMT_STEPS, at, "SETTLED".equals(st) ? "done" : "DISPUTED".equals(st) ? "fail" : "run"));
        Map<String, Object> w = switch (st) {
            case "PENDING_BUYER" -> buyerOwner(null, r.get("buyer"), "请采购方核对金额并提交给供应商");
            case "PENDING_SUPPLIER" -> supplierOwner(r.get("supplier_id"), r.get("supplier_name"), "请供应商确认对账金额，有出入可提出异议");
            case "DISPUTED" -> buyerOwner(null, r.get("buyer"), "供应商有异议，请采购方沟通并重新核对");
            case "SUPPLIER_CONFIRMED" -> buyerOwner(null, r.get("buyer"), "供应商已确认，请采购方完成结算并填写支付机构");
            default -> null;
        };
        if (w != null) out.put("owner", w);
    }

    private void checkOrderAccess(Map<String, Object> o) {
        if (CurrentUser.has("ADMIN", "WH_ADMIN")) return;
        if (CurrentUser.has("BUYER") && Biz.user().equals(o.get("buyer"))) return;
        if (CurrentUser.has("SUPPLIER")) {
            Long sid = biz.supplierScope();
            if (sid != null && sid.longValue() == ((Number) o.get("supplier_id")).longValue() && !List.of("PENDING_APPROVAL", "APPROVAL_REJECTED").contains(o.get("status"))) return;
        }
        throw new BizException(403, "没有权限查看这张单据");
    }
}
