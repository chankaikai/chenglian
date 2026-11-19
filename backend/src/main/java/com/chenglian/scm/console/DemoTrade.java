package com.chenglian.scm.console;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 演示业务单据：4 张采购订单覆盖主要状态——已结算（含发货、入库、验收、对账、付款）、运输中、生产中、待接单。
 * 依赖演示主数据（DemoData）和演示账号；单号以 DEMO-PO- 开头，已存在则整体跳过，可重复执行。
 */
@Component
@RequiredArgsConstructor
public class DemoTrade {

    private final JdbcTemplate jdbc;

    private Long idOf(String sql, Object... a) {
        List<Long> l = jdbc.queryForList(sql, Long.class, a);
        return l.isEmpty() ? null : l.get(0);
    }

    private long insert(String sql, Object... a) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(c -> {
            PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < a.length; i++) ps.setObject(i + 1, a[i]);
            return ps;
        }, kh);
        return kh.getKey().longValue();
    }

    /** 返回新建订单数；缺少演示主数据或演示账号时返回 0。 */
    @Transactional
    public int seed() {
        if (idOf("SELECT id FROM sc_order WHERE no='DEMO-PO-0001'") != null) return 0;
        Long sup = idOf("SELECT id FROM bd_supplier WHERE code='SUP001'");
        Long wh = idOf("SELECT id FROM bd_warehouse WHERE code='WH01'");
        Long s1 = idOf("SELECT id FROM bd_sku WHERE code='SKU001'"), s2 = idOf("SELECT id FROM bd_sku WHERE code='SKU002'");
        List<Map<String, Object>> b = jdbc.queryForList("SELECT username, real_name FROM sys_user WHERE username='demo_buyer' AND deleted=0");
        if (sup == null || wh == null || s1 == null || s2 == null || b.isEmpty()) return 0;
        String buyer = (String) b.get(0).get("username"), buyerName = (String) b.get(0).get("real_name");
        LocalDate today = LocalDate.now();

        // 1) 已结算：全流程
        long o1 = order("DEMO-PO-0001", sup, buyer, buyerName, wh, today.minusDays(3), "8650.00", "CLOSED");
        long i1 = item(o1, s1, 100, "86.5000", "8650.00", 100, 100, 100);
        long sh1 = insert("INSERT INTO sc_shipment (no,order_id,supplier_id,buyer,warehouse_id,ship_method,carrier_name,tracking_no,ship_date,status,reviewer,reviewed_at,arrived_at,signed_at,signed_by,created_by,created_at) "
                + "VALUES ('DEMO-SH-0001',?,?,?,?,'EXPRESS','顺丰速运','SF-DEMO-0001',?,'SIGNED','demo_wh_admin',NOW(),NOW(),NOW(),'demo_wh_admin','demo_supplier',NOW())", o1, sup, buyer, wh, today.minusDays(20));
        insert("INSERT INTO sc_shipment_item (shipment_id,order_item_id,sku_id,qty,received_qty,batch_no) VALUES (?,?,?,100,100,'DEMO-B1')", sh1, i1, s1);
        long in1 = insert("INSERT INTO sc_inbound (no,warehouse_id,type,shipment_id,order_id,supplier_id,remark,created_by,created_at) VALUES ('DEMO-IN-0001',?,'PURCHASE',?,?,?,'演示入库','demo_wh_admin',NOW())", wh, sh1, o1, sup);
        insert("INSERT INTO sc_inbound_item (inbound_id,sku_id,qty,batch_no,location_id) VALUES (?,?,100,'DEMO-B1',0)", in1, s1);
        jdbc.update("INSERT INTO sc_stock (warehouse_id,sku_id,batch_no,location_id,qty,updated_at) VALUES (?,?,'DEMO-B1',0,100,NOW()) ON DUPLICATE KEY UPDATE qty=qty+100, updated_at=NOW()", wh, s1);
        BigDecimal bal = jdbc.queryForObject("SELECT COALESCE(SUM(qty),0) FROM sc_stock WHERE warehouse_id=? AND sku_id=?", BigDecimal.class, wh, s1);
        jdbc.update("INSERT INTO sc_stock_txn (warehouse_id,sku_id,batch_no,location_id,txn_type,qty,balance,ref_type,ref_no,remark,created_by,created_at) VALUES (?,?,'DEMO-B1',0,'INBOUND',100,?,'INBOUND','DEMO-IN-0001','演示入库','demo_wh_admin',NOW())", wh, s1, bal);
        long ac1 = insert("INSERT INTO sc_accept (no,shipment_id,order_id,supplier_id,buyer,sku_id,recv_qty,accept_qty,reject_qty,result,remark,created_by,created_at) VALUES ('DEMO-AC-0001',?,?,?,?,?,100,100,0,'PASS','演示验收，全部合格',?,NOW())", sh1, o1, sup, buyer, s1, buyer);
        long st1 = insert("INSERT INTO sc_statement (no,accept_id,order_id,supplier_id,buyer,qty,amount,invoice_no,invoice_amount,status,verified_at,confirmed_at,settled_at,created_by,created_at) "
                + "VALUES ('DEMO-ST-0001',?,?,?,?,100,8650.00,'FP-DEMO-0001',8650.00,'SETTLED',NOW(),NOW(),NOW(),?,NOW())", ac1, o1, sup, buyer, buyer);
        jdbc.update("INSERT INTO sc_payable (statement_id,supplier_id,buyer,amount,status,paid_at,paid_by,pay_bank,pay_ref,created_at) VALUES (?,?,?,8650.00,'PAID',NOW(),?,'visa','DEMO-PAY-0001',NOW())", st1, sup, buyer, buyer);

        // 2) 运输中：已发货、物流在途
        long o2 = order("DEMO-PO-0002", sup, buyer, buyerName, wh, today.plusDays(5), "5376.00", "SHIPPED");
        long i2 = item(o2, s2, 48, "112.0000", "5376.00", 48, 0, 0);
        long sh2 = insert("INSERT INTO sc_shipment (no,order_id,supplier_id,buyer,warehouse_id,ship_method,carrier_name,tracking_no,ship_date,status,reviewer,reviewed_at,created_by,created_at) "
                + "VALUES ('DEMO-SH-0002',?,?,?,?,'LTL','德邦物流','DB-DEMO-0002',?,'IN_TRANSIT','demo_wh_admin',NOW(),'demo_supplier',NOW())", o2, sup, buyer, wh, today.minusDays(1));
        insert("INSERT INTO sc_shipment_item (shipment_id,order_item_id,sku_id,qty,received_qty,batch_no) VALUES (?,?,?,48,0,'DEMO-B2')", sh2, i2, s2);
        long lg = insert("INSERT INTO sc_logistics (no,shipment_id,carrier,vehicle_no,driver,driver_phone,plan_arrive_date,status,dispatched_at,created_by,created_at) VALUES ('DEMO-LG-0002',?,'德邦物流','沪A·DEMO2','演示司机','13900000000',?,'IN_TRANSIT',NOW(),'demo_wh_admin',NOW())", sh2, today.plusDays(2));
        jdbc.update("UPDATE sc_shipment SET logistics_id=? WHERE id=?", lg, sh2);

        // 3) 生产中、4) 待供应商接单
        long o3 = order("DEMO-PO-0003", sup, buyer, buyerName, wh, today.plusDays(14), "20760.00", "IN_PRODUCTION");
        item(o3, s1, 240, "86.5000", "20760.00", 0, 0, 0);
        long o4 = order("DEMO-PO-0004", sup, buyer, buyerName, wh, today.plusDays(21), "8064.00", "CREATED");
        item(o4, s2, 72, "112.0000", "8064.00", 0, 0, 0);
        return 4;
    }

    private long order(String no, long sup, String buyer, String buyerName, long wh, LocalDate delivery, String total, String status) {
        return insert("INSERT INTO sc_order (no,supplier_id,buyer,buyer_name,warehouse_id,address,delivery_date,total_amount,status,remark,confirmed_at,created_by,created_at) "
                + "VALUES (?,?,?,?,?,'演示仓库收货地址',?,?,?,'演示数据',NOW(),?,NOW())", no, sup, buyer, buyerName, wh, java.sql.Date.valueOf(delivery), new BigDecimal(total), status, buyer);
    }

    private long item(long order, long sku, int qty, String price, String amount, int shipped, int received, int accepted) {
        return insert("INSERT INTO sc_order_item (order_id,sku_id,qty,price,amount,shipped_qty,received_qty,accepted_qty) VALUES (?,?,?,?,?,?,?,?)",
                order, sku, qty, new BigDecimal(price), new BigDecimal(amount), shipped, received, accepted);
    }
}
