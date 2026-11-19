package com.chenglian.scm.console;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 演示业务数据：供应商、分类、商品 SPU/SKU、供货关系、仓库与库位，以及演示订单（DemoTrade）。可重复执行，已存在的编码会跳过。 */
@Component
@RequiredArgsConstructor
public class DemoData {

    private final JdbcTemplate jdbc;
    private final DemoTrade trade;

    public String seed() {
        String now = "NOW()";
        String ins = "created_by, created_at";
        jdbc.update("INSERT IGNORE INTO bd_supplier (code,name,short_name,contact,phone,coop_status," + ins + ") VALUES "
                + "('SUP001','华东电子元件有限公司','华东电子','李明','13800001111','ACTIVE','demo'," + now + "),"
                + "('SUP002','南方包装材料有限公司','南方包装','王芳','13800002222','ACTIVE','demo'," + now + ")");
        jdbc.update("INSERT IGNORE INTO bd_category (code,name,attr_template,sort_no," + ins + ") VALUES "
                + "('C01','电子元件','电压,功率',1,'demo'," + now + "),('C02','包装材料','材质,尺寸',2,'demo'," + now + ")");
        jdbc.update("INSERT IGNORE INTO bd_spu (code,name,category_id,brand,base_unit,attrs,status," + ins + ") "
                + "SELECT 'SPU001','控制模块',(SELECT id FROM bd_category WHERE code='C01'),'华芯','件','电压=12V；功率=5W','ENABLED','demo'," + now + " FROM DUAL "
                + "UNION ALL SELECT 'SPU002','瓦楞纸箱',(SELECT id FROM bd_category WHERE code='C02'),'南包','个','材质=五层瓦楞；尺寸=40x30x25','ENABLED','demo'," + now + " FROM DUAL");
        jdbc.update("INSERT IGNORE INTO bd_sku (code,spu_id,spec,unit,pack_unit,pack_ratio,ref_price,status," + ins + ") "
                + "SELECT 'SKU001',(SELECT id FROM bd_spu WHERE code='SPU001'),'标准版','件','箱',24,86.5,'ENABLED','demo'," + now + " FROM DUAL "
                + "UNION ALL SELECT 'SKU002',(SELECT id FROM bd_spu WHERE code='SPU001'),'增强版','件','箱',24,112,'ENABLED','demo'," + now + " FROM DUAL "
                + "UNION ALL SELECT 'SKU003',(SELECT id FROM bd_spu WHERE code='SPU002'),'40x30x25','个','捆',50,3.2,'ENABLED','demo'," + now + " FROM DUAL");
        jdbc.update("INSERT IGNORE INTO bd_sku_supplier (sku_id,supplier_id,supplier_sku_code,moq,lead_days,price," + ins + ") "
                + "SELECT k.id, s.id, CONCAT('V-',k.code), 24, 7, k.ref_price, 'demo'," + now + " FROM bd_sku k JOIN bd_supplier s ON s.code='SUP001' WHERE k.code IN ('SKU001','SKU002') "
                + "UNION ALL SELECT k.id, s.id, CONCAT('V-',k.code), 50, 5, k.ref_price, 'demo'," + now + " FROM bd_sku k JOIN bd_supplier s ON s.code='SUP002' WHERE k.code='SKU003'");
        jdbc.update("INSERT IGNORE INTO bd_warehouse (code,name,address,status," + ins + ") VALUES "
                + "('WH01','一号仓','上海市松江区示范路 100 号','ENABLED','demo'," + now + "),('WH02','二号仓','苏州市工业园区示范路 8 号','ENABLED','demo'," + now + ")");
        jdbc.update("INSERT IGNORE INTO bd_location (warehouse_id,code,name,status," + ins + ") "
                + "SELECT w.id, l.c, l.n, 'ENABLED', 'demo'," + now + " FROM bd_warehouse w JOIN "
                + "(SELECT 'A-01' c,'A 区 1 位' n UNION ALL SELECT 'A-02','A 区 2 位' UNION ALL SELECT 'B-01','B 区 1 位') l WHERE w.code IN ('WH01','WH02')");
        jdbc.update("UPDATE sys_user SET supplier_id=(SELECT id FROM bd_supplier WHERE code='SUP001') WHERE username='demo_supplier' AND supplier_id IS NULL");
        jdbc.update("UPDATE bd_warehouse SET manager_id=(SELECT id FROM sys_user WHERE username='demo_wh_admin' AND deleted=0) WHERE code='WH01' AND manager_id IS NULL");
        int orders = trade.seed();
        return "已加载演示主数据：2 家供应商、2 个分类、2 个商品（3 个 SKU）、供货关系、2 个仓库及库位" + (orders > 0 ? "；演示订单 " + orders + " 张（已结算 / 运输中 / 生产中 / 待接单）" : "");
    }
}
