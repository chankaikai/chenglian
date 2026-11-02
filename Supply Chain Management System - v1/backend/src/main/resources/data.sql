INSERT IGNORE INTO warehouse(code,name,address,status) VALUES ('WH-SH','上海中心仓','上海市浦东新区',1),('WH-SZ','深圳分拨仓','广东省深圳市',1);
INSERT IGNORE INTO product(code,name,category,unit,purchase_price,sale_price,safety_stock,status) VALUES
('SKU-001','工业级传感器','电子元件','件',120.00,168.00,20,1),('SKU-002','智能控制模块','电子元件','件',280.00,368.00,10,1),('SKU-003','不锈钢紧固件','五金配件','箱',45.00,68.00,30,1),('SKU-004','物流周转箱','包装耗材','个',32.00,49.00,15,1);
INSERT IGNORE INTO partner(code,name,type,contact,phone,address,status) VALUES ('SUP-001','华东精密供应','SUPPLIER','林经理','021-5558-2010','上海市闵行区',1),('SUP-002','深南电子科技','SUPPLIER','周女士','0755-8820-1199','深圳市南山区',1),('CUS-001','远航智能制造','CUSTOMER','赵先生','021-6088-3021','上海市嘉定区',1),('CUS-002','云启设备集成','CUSTOMER','陈经理','0755-2290-7440','深圳市福田区',1);
