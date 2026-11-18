-- v1.3 发货申请 → 仓储审核 → 物流单 → 在途 → 收货确认入库；库存、入库、出库、异常
CREATE TABLE IF NOT EXISTS sc_shipment (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  no VARCHAR(32) NOT NULL,
  order_id BIGINT NOT NULL,
  supplier_id BIGINT NOT NULL,
  buyer VARCHAR(64) NOT NULL,
  warehouse_id BIGINT NOT NULL,
  ship_method VARCHAR(16) NOT NULL COMMENT 'EXPRESS/LTL/FTL/SELF/OTHER',
  carrier_name VARCHAR(80),
  tracking_no VARCHAR(60),
  ship_date DATE,
  remark VARCHAR(300),
  status VARCHAR(20) NOT NULL,
  review_comment VARCHAR(300),
  reviewer VARCHAR(64),
  reviewed_at DATETIME,
  logistics_id BIGINT,
  arrived_at DATETIME,
  signed_at DATETIME,
  signed_by VARCHAR(64),
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_ship_no (no), KEY idx_ship_order (order_id), KEY idx_ship_status (status)
) COMMENT='发货单';

CREATE TABLE IF NOT EXISTS sc_shipment_item (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  shipment_id BIGINT NOT NULL,
  order_item_id BIGINT NOT NULL,
  sku_id BIGINT NOT NULL,
  qty DECIMAL(14,2) NOT NULL,
  received_qty DECIMAL(14,2) NOT NULL DEFAULT 0,
  batch_no VARCHAR(40),
  KEY idx_si_ship (shipment_id)
) COMMENT='发货明细';

CREATE TABLE IF NOT EXISTS sc_logistics (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  no VARCHAR(32) NOT NULL,
  shipment_id BIGINT NOT NULL,
  carrier VARCHAR(80) NOT NULL,
  vehicle_no VARCHAR(30),
  driver VARCHAR(40),
  driver_phone VARCHAR(30),
  plan_arrive_date DATE,
  status VARCHAR(16) NOT NULL DEFAULT 'IN_TRANSIT',
  delay_reason VARCHAR(300),
  dispatched_at DATETIME,
  created_by VARCHAR(64), created_at DATETIME,
  UNIQUE KEY uk_logi_no (no), KEY idx_logi_ship (shipment_id)
) COMMENT='物流单';

CREATE TABLE IF NOT EXISTS sc_track (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  shipment_id BIGINT NOT NULL,
  node_type VARCHAR(12) NOT NULL COMMENT 'DISPATCH/TRANSIT/ARRIVE/DELAY/SIGN',
  location VARCHAR(100),
  note VARCHAR(300),
  created_by VARCHAR(64), created_at DATETIME,
  KEY idx_track_ship (shipment_id)
) COMMENT='在途节点';

CREATE TABLE IF NOT EXISTS sc_stock (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  warehouse_id BIGINT NOT NULL,
  sku_id BIGINT NOT NULL,
  batch_no VARCHAR(40) NOT NULL DEFAULT '',
  location_id BIGINT NOT NULL DEFAULT 0,
  qty DECIMAL(16,2) NOT NULL DEFAULT 0,
  updated_at DATETIME,
  UNIQUE KEY uk_stock (warehouse_id, sku_id, batch_no, location_id)
) COMMENT='库存（仓库+物料+批次+库位）';

CREATE TABLE IF NOT EXISTS sc_stock_txn (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  warehouse_id BIGINT NOT NULL,
  sku_id BIGINT NOT NULL,
  batch_no VARCHAR(40) NOT NULL DEFAULT '',
  location_id BIGINT NOT NULL DEFAULT 0,
  txn_type VARCHAR(20) NOT NULL COMMENT 'INBOUND/OUTBOUND/COUNT_ADJUST',
  qty DECIMAL(16,2) NOT NULL COMMENT '正数入库，负数出库',
  balance DECIMAL(16,2) NOT NULL COMMENT '该仓库该物料变动后的总库存',
  ref_type VARCHAR(16),
  ref_no VARCHAR(40),
  remark VARCHAR(200),
  created_by VARCHAR(64), created_at DATETIME,
  KEY idx_txn_ws (warehouse_id, sku_id)
) COMMENT='库存流水';

CREATE TABLE IF NOT EXISTS sc_stock_limit (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  warehouse_id BIGINT NOT NULL,
  sku_id BIGINT NOT NULL,
  min_qty DECIMAL(16,2),
  max_qty DECIMAL(16,2),
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_limit (warehouse_id, sku_id)
) COMMENT='库存上下限';

CREATE TABLE IF NOT EXISTS sc_inbound (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  no VARCHAR(32) NOT NULL,
  warehouse_id BIGINT NOT NULL,
  type VARCHAR(12) NOT NULL COMMENT 'PURCHASE/OTHER',
  shipment_id BIGINT,
  order_id BIGINT,
  supplier_id BIGINT,
  remark VARCHAR(300),
  created_by VARCHAR(64), created_at DATETIME,
  UNIQUE KEY uk_in_no (no)
) COMMENT='入库单';

CREATE TABLE IF NOT EXISTS sc_inbound_item (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  inbound_id BIGINT NOT NULL,
  sku_id BIGINT NOT NULL,
  qty DECIMAL(16,2) NOT NULL,
  batch_no VARCHAR(40),
  location_id BIGINT,
  KEY idx_ii (inbound_id)
) COMMENT='入库明细';

CREATE TABLE IF NOT EXISTS sc_outbound (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  no VARCHAR(32) NOT NULL,
  warehouse_id BIGINT NOT NULL,
  type VARCHAR(12) NOT NULL COMMENT 'RETURN/OTHER',
  ref_no VARCHAR(40),
  supplier_id BIGINT,
  reason VARCHAR(300),
  created_by VARCHAR(64), created_at DATETIME,
  UNIQUE KEY uk_out_no (no)
) COMMENT='出库单';

CREATE TABLE IF NOT EXISTS sc_outbound_item (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  outbound_id BIGINT NOT NULL,
  sku_id BIGINT NOT NULL,
  qty DECIMAL(16,2) NOT NULL,
  batch_no VARCHAR(40),
  KEY idx_oi (outbound_id)
) COMMENT='出库明细';

CREATE TABLE IF NOT EXISTS sc_exception (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  no VARCHAR(32) NOT NULL,
  exc_type VARCHAR(20) NOT NULL COMMENT 'INVENTORY_DIFF/LOGISTICS_DELAY/DAMAGE/QUALITY/SUPPLIER_DELAY/OTHER',
  shipment_id BIGINT,
  order_id BIGINT,
  description VARCHAR(500) NOT NULL,
  status VARCHAR(12) NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/HANDLED',
  handle_note VARCHAR(500),
  handler VARCHAR(64),
  handled_at DATETIME,
  created_by VARCHAR(64), created_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_exc_no (no), KEY idx_exc_status (status)
) COMMENT='异常单';

-- 质检报告与验收表在 v1.4 建；附件校验会用到 sc_qc_report / sc_accept 的 supplier_id、buyer 列
