-- v1.2 需求 → 报价 → 订单 → 接单 → 生产反馈
CREATE TABLE IF NOT EXISTS sc_demand (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  no VARCHAR(32) NOT NULL,
  sku_id BIGINT NOT NULL,
  qty DECIMAL(14,2) NOT NULL,
  expect_date DATE NOT NULL,
  warehouse_id BIGINT NOT NULL,
  remark VARCHAR(300),
  status VARCHAR(20) NOT NULL DEFAULT 'PENDING_RESPONSE',
  selected_quote_id BIGINT,
  buyer VARCHAR(64) NOT NULL,
  buyer_name VARCHAR(64),
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_demand_no (no),
  KEY idx_demand_buyer (buyer), KEY idx_demand_status (status)
) COMMENT='采购需求';

CREATE TABLE IF NOT EXISTS sc_quote (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  demand_id BIGINT NOT NULL,
  supplier_id BIGINT NOT NULL,
  price DECIMAL(14,4) NOT NULL,
  qty DECIMAL(14,2) NOT NULL COMMENT '可供数量',
  earliest_date DATE NOT NULL COMMENT '最早交期',
  remark VARCHAR(300),
  status VARCHAR(16) NOT NULL DEFAULT 'SUBMITTED' COMMENT 'SUBMITTED/SELECTED/REJECTED/WITHDRAWN',
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_quote (demand_id, supplier_id)
) COMMENT='供应商报价';

CREATE TABLE IF NOT EXISTS sc_order (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  no VARCHAR(32) NOT NULL,
  demand_id BIGINT,
  quote_id BIGINT,
  supplier_id BIGINT NOT NULL,
  buyer VARCHAR(64) NOT NULL,
  buyer_name VARCHAR(64),
  warehouse_id BIGINT NOT NULL,
  address VARCHAR(200),
  delivery_date DATE NOT NULL,
  total_amount DECIMAL(16,2) NOT NULL DEFAULT 0,
  status VARCHAR(24) NOT NULL,
  reason VARCHAR(300) COMMENT '驳回/拒单/取消原因',
  delay_warn TINYINT NOT NULL DEFAULT 0 COMMENT '预计完成晚于交期',
  remark VARCHAR(300),
  confirmed_at DATETIME,
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_order_no (no),
  KEY idx_order_buyer (buyer), KEY idx_order_supplier (supplier_id), KEY idx_order_status (status)
) COMMENT='采购订单';

CREATE TABLE IF NOT EXISTS sc_order_item (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  order_id BIGINT NOT NULL,
  sku_id BIGINT NOT NULL,
  qty DECIMAL(14,2) NOT NULL,
  price DECIMAL(14,4) NOT NULL,
  amount DECIMAL(16,2) NOT NULL,
  shipped_qty DECIMAL(14,2) NOT NULL DEFAULT 0,
  received_qty DECIMAL(14,2) NOT NULL DEFAULT 0,
  accepted_qty DECIMAL(14,2) NOT NULL DEFAULT 0,
  KEY idx_item_order (order_id)
) COMMENT='订单明细';

CREATE TABLE IF NOT EXISTS sc_prod_feedback (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  order_id BIGINT NOT NULL,
  stage VARCHAR(16) NOT NULL COMMENT 'PREPARING/PRODUCING/QC/PACKING/READY',
  expect_finish DATE,
  exception_note VARCHAR(300),
  created_by VARCHAR(64), created_at DATETIME,
  KEY idx_pf_order (order_id)
) COMMENT='生产反馈';
