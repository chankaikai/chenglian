package com.chenglian.scm.board;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;

/** 主链路看板：需求→报价→订单→发货→入库→验收→对账，统计各环节单据数量与卡点（只读聚合）。 */
@Service
public class BoardService {

    private record Stage(String key, String name, String table, String noCol, String route, String active) {}

    private static final List<Stage> STAGES = List.of(
            new Stage("demand", "采购需求", "sc_demand", "no", "/buyer/demands", "status IN ('PENDING_RESPONSE','QUOTED','CONFIRMED')"),
            new Stage("order", "采购订单", "sc_order", "no", "/buyer/orders", "status IN ('PENDING_APPROVAL','CREATED','APPROVAL_REJECTED','SUPPLIER_REJECTED')"),
            new Stage("shipment", "发货物流", "sc_shipment", "no", "/wms/shipments", "status IN ('PENDING_REVIEW','REVIEWED','ARRIVED')"),
            new Stage("return", "退换货", "sc_return", "no", "/buyer/returns", "status IN ('PENDING_APPROVAL','APPLIED','REISSUING','REFUNDING')"),
            new Stage("statement", "对账结算", "sc_statement", "no", "/buyer/statements", "status IN ('PENDING_BUYER','PENDING_SUPPLIER','DISPUTED','SUPPLIER_CONFIRMED')"));


    private final JdbcTemplate jdbc;
    private final double slaHours;
    private final long slaMinutes;

    public BoardService(JdbcTemplate jdbc, @Value("${scm.sla.hours:24}") double slaHours) {
        this.jdbc = jdbc;
        this.slaHours = slaHours;
        this.slaMinutes = Math.max(1, Math.round(slaHours * 60));
    }

    public Map<String, Object> overview() {
        List<Map<String, Object>> stages = new ArrayList<>();
        List<Map<String, Object>> stuck = new ArrayList<>();
        for (Stage s : STAGES) {
            String t = s.table();
            long total = count("SELECT COUNT(*) FROM " + t + " WHERE deleted=0");
            long active = count("SELECT COUNT(*) FROM " + t + " WHERE deleted=0 AND " + "(" + s.active() + ")");
            String ts = "COALESCE(updated_at, created_at)";
            long overdue = count("SELECT COUNT(*) FROM " + t + " WHERE deleted=0 AND " + "(" + s.active() + ")"
                    + " AND " + ts + " < DATE_SUB(NOW(), INTERVAL " + slaMinutes + " MINUTE)");
            long today = count("SELECT COUNT(*) FROM " + t + " WHERE deleted=0 AND DATE(created_at)=CURDATE()");
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", s.key());
            m.put("name", s.name());
            m.put("route", s.route());
            m.put("total", total);
            m.put("active", active);
            m.put("overdue", overdue);
            m.put("today", today);
            stages.add(m);
            stuck.addAll(jdbc.queryForList("SELECT '" + s.name() + "' AS stage, " + s.noCol() + " AS docNo, status, "
                    + "TIMESTAMPDIFF(MINUTE, " + ts + ", NOW()) AS waitMinutes, '" + s.route() + "' AS route FROM " + t
                    + " WHERE deleted=0 AND " + "(" + s.active() + ")" + " AND " + ts + " < DATE_SUB(NOW(), INTERVAL " + slaMinutes
                    + " MINUTE) ORDER BY " + ts + " LIMIT 10"));
        }
        stuck.sort((a, b) -> Long.compare(((Number) b.get("waitMinutes")).longValue(), ((Number) a.get("waitMinutes")).longValue()));
        if (stuck.size() > 15) stuck = new ArrayList<>(stuck.subList(0, 15));
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("stages", stages);
        r.put("stuck", stuck);
        r.put("slaHours", slaHours);
        return r;
    }

    private long count(String sql) {
        Long n = jdbc.queryForObject(sql, Long.class);
        return n == null ? 0 : n;
    }
}
