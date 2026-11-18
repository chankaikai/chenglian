package com.chenglian.scm.workflow;

import com.chenglian.scm.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 「待我办理」：审批引擎只管单据内部的审批节点，审批之外需要本人动手的事（供应商报价、接单，采购方选报价、下单……）
 * 由这里的目录说明：某类单据处于某些状态时，哪个角色该做什么、做完会怎样。工作台和审批中心的「待我办理」按它生成。
 * 每个业务版本在 CATALOG 里追加自己的条目即可。
 */
@Service
@RequiredArgsConstructor
public class FlowGuide {

    private final JdbcTemplate jdbc;

    /**
     * kind 单据类型；statuses 触发的状态；role 办理角色；where 额外条件，可用 {SID}（我所属的供应商 id）和 {USER}（我的账号）；
     * 采购方只看到自己的单据、供应商只看到自己的单据，是靠 where 里的 {SID}/{USER} 限定的。
     */
    record Entry(String kind, String stage, String statuses, String role, String where, String doWhat, String then, String route) {
    }

    /** 单据类型 → 表:单号列 */
    private static final Map<String, String> TABLE = Map.of(
            "DEMAND", "sc_demand:no", "ORDER", "sc_order:no", "SHIPMENT", "sc_shipment:no", "RETURN", "sc_return:no", "STATEMENT", "sc_statement:no");

    private static final String RELATED = "EXISTS (SELECT 1 FROM bd_sku_supplier ss WHERE ss.sku_id=t.sku_id AND ss.supplier_id={SID} AND ss.deleted=0)";

    private static final List<Entry> CATALOG = List.of(
            new Entry("DEMAND", "采购需求", "PENDING_RESPONSE,QUOTED", "SUPPLIER",
                    RELATED + " AND NOT EXISTS (SELECT 1 FROM sc_quote q WHERE q.demand_id=t.id AND q.supplier_id={SID} AND q.status<>'WITHDRAWN')",
                    "你供货范围内的新需求，请报价（单价、可供数量、最早交期）", "采购方比价后选定报价并下单", "/supplier/demands"),
            new Entry("DEMAND", "采购需求", "QUOTED", "BUYER", "t.buyer={USER}",
                    "已收到供应商报价，请比较价格、交期和历史合作后选定一份", "选定后可以生成订单", "/buyer/quotes"),
            new Entry("DEMAND", "采购需求", "CONFIRMED", "BUYER", "t.buyer={USER}",
                    "报价已选定，请据此创建采购订单", "订单达到审批阈值时先审批，再发给供应商接单", "/buyer/orders"),
            new Entry("ORDER", "采购订单", "CREATED", "SUPPLIER", "t.supplier_id={SID}",
                    "收到新订单，请确认接单（或说明原因拒单）", "接单后安排生产并反馈进度", "/supplier/orders"),
            new Entry("ORDER", "采购订单", "CONFIRMED,IN_PRODUCTION", "SUPPLIER", "t.supplier_id={SID}",
                    "订单已接，请反馈生产进度", "生产完成后提交发货申请", "/supplier/orders"),
            new Entry("ORDER", "采购订单", "APPROVAL_REJECTED", "BUYER", "t.buyer={USER}",
                    "订单审批被驳回，请按驳回原因处理后重新提交，或取消订单", "重新提交后再次审批", "/buyer/orders"),
            new Entry("ORDER", "采购订单", "SUPPLIER_REJECTED", "BUYER", "t.buyer={USER}",
                    "供应商拒绝接单，请到报价查看改选其他供应商的报价，或取消订单", "改选后重新生成订单", "/buyer/orders"),
            new Entry("SHIPMENT", "发货单", "PENDING_REVIEW", "WH_ADMIN", "1=1",
                    "供应商提交了发货申请，请审核数量、物流方式和照片", "通过后生成物流单发运", "/wms/shipments"),
            new Entry("SHIPMENT", "发货单", "REVIEWED", "WH_ADMIN", "1=1",
                    "发货申请已审核通过，请生成物流单并发运", "发运后采购方可追踪在途", "/wms/shipments"),
            new Entry("SHIPMENT", "发货单", "IN_TRANSIT,ARRIVED", "WH_ADMIN", "1=1",
                    "货物在途或已到达，请跟踪节点，到达后做收货确认", "收货确认后自动入库并通知采购方验收", "/wms/shipments"),
            new Entry("SHIPMENT", "发货单", "REVIEW_REJECTED", "SUPPLIER", "t.supplier_id={SID}",
                    "发货申请被仓储驳回，请按原因修改后重新提交，或撤销", "重新提交后再次审核", "/supplier/shipments"),
            new Entry("RETURN", "退换货单", "APPLIED", "SUPPLIER", "t.supplier_id={SID}",
                    "采购方申请了退换货，请选择补发或退款", "仓储办理退货出库后办结", "/supplier/returns"),
            new Entry("RETURN", "退换货单", "REISSUING,REFUNDING", "WH_ADMIN", "t.outbound_no IS NULL",
                    "退换货已确认处理方式，请办理退货出库", "出库后由供应商办结", "/wms/returns"),
            new Entry("RETURN", "退换货单", "REISSUING,REFUNDING", "SUPPLIER", "t.supplier_id={SID} AND t.outbound_no IS NOT NULL",
                    "退货已出库，请办结（补发单号或退款说明）", "办结后采购方收到通知", "/supplier/returns"),
            new Entry("RETURN", "退换货单", "APPROVAL_REJECTED", "BUYER", "t.buyer={USER}",
                    "退换货审批被驳回，可取消或重新申请", "按驳回原因调整", "/buyer/returns"),
            new Entry("STATEMENT", "对账单", "PENDING_BUYER,DISPUTED", "BUYER", "t.buyer={USER}",
                    "对账单待核对金额、数量并录入发票", "提交后供应商确认", "/buyer/statements"),
            new Entry("STATEMENT", "对账单", "PENDING_SUPPLIER", "SUPPLIER", "t.supplier_id={SID}",
                    "对账单待确认，金额有出入可提出异议", "确认后生成应付账单", "/supplier/statements"),
            new Entry("STATEMENT", "对账单", "SUPPLIER_CONFIRMED", "BUYER", "t.buyer={USER}",
                    "供应商已确认对账单，请办理结算", "结算后订单关闭", "/buyer/statements"));

    /** 审批以外、需要本人动手办理的单据 */
    public List<Map<String, Object>> actions(LoginUser u) {
        boolean admin = u.getRoles().contains("ADMIN");
        Long sid = null;
        if (u.getRoles().contains("SUPPLIER")) {
            List<Long> r = jdbc.queryForList("SELECT supplier_id FROM sys_user WHERE id=? AND supplier_id IS NOT NULL", Long.class, u.getUserId());
            if (!r.isEmpty()) sid = r.get(0);
        }
        Map<String, String> roleNames = new HashMap<>();
        jdbc.query("SELECT code, name FROM sys_role", rs -> {
            roleNames.put(rs.getString(1), rs.getString(2));
        });
        List<Map<String, Object>> out = new ArrayList<>();
        for (Entry x : CATALOG) {
            if (admin || !u.getRoles().contains(x.role())) continue;   // 管理员不参与业务办理，也就没有待办
            if (x.where().contains("{SID}") && sid == null) continue;
            String[] tc = TABLE.get(x.kind()).split(":");
            String in = Arrays.stream(x.statuses().split(",")).map(s -> "'" + s + "'").collect(Collectors.joining(","));
            String where = x.where().replace("{SID}", String.valueOf(sid)).replace("{USER}", "'" + u.getUsername().replace("'", "''") + "'");
            try {
                for (Map<String, Object> row : jdbc.queryForList("SELECT t.id, t." + tc[1] + " AS no, t.status, TIMESTAMPDIFF(MINUTE, COALESCE(t.updated_at, t.created_at), NOW()) AS wait FROM "
                        + tc[0] + " t WHERE t.deleted=0 AND t.status IN (" + in + ") AND " + where + " ORDER BY t.id DESC LIMIT 30")) {
                    Map<String, Object> m = new LinkedHashMap<>(row);
                    m.put("kind", x.kind());
                    m.put("stage", x.stage());
                    m.put("doWhat", x.doWhat());
                    m.put("then", x.then());
                    m.put("route", x.route());
                    m.put("roles", List.of(roleNames.getOrDefault(x.role(), x.role())));
                    out.add(m);
                }
            } catch (Exception ignore) { /* 某一项查询失败时跳过，不影响其他项 */ }
        }
        out.sort((a, b) -> Long.compare(((Number) b.getOrDefault("wait", 0)).longValue(), ((Number) a.getOrDefault("wait", 0)).longValue()));
        return out;
    }
}
