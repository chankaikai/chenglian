-- v1.4 验收、退换货、对账结算、质检报告
CREATE TABLE IF NOT EXISTS sc_accept (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  no VARCHAR(32) NOT NULL,
  shipment_id BIGINT NOT NULL,
  order_id BIGINT NOT NULL,
  supplier_id BIGINT NOT NULL,
  buyer VARCHAR(64) NOT NULL,
  sku_id BIGINT NOT NULL,
  recv_qty DECIMAL(14,2) NOT NULL,
  accept_qty DECIMAL(14,2) NOT NULL,
  reject_qty DECIMAL(14,2) NOT NULL DEFAULT 0,
  returned_qty DECIMAL(14,2) NOT NULL DEFAULT 0 COMMENT '已申请退换货的不合格数量',
  result VARCHAR(10) NOT NULL COMMENT 'PASS/PARTIAL/FAIL',
  remark VARCHAR(300),
  created_by VARCHAR(64), created_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_accept_no (no), UNIQUE KEY uk_accept_ship (shipment_id), KEY idx_accept_buyer (buyer), KEY idx_accept_supplier (supplier_id)
) COMMENT='收货验收';

CREATE TABLE IF NOT EXISTS sc_qc_report (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  no VARCHAR(32) NOT NULL,
  order_id BIGINT NOT NULL,
  shipment_id BIGINT,
  supplier_id BIGINT NOT NULL,
  buyer VARCHAR(64) NOT NULL,
  conclusion VARCHAR(8) NOT NULL COMMENT 'PASS/FAIL',
  remark VARCHAR(300),
  created_by VARCHAR(64), created_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_qc_no (no), KEY idx_qc_order (order_id)
) COMMENT='质检报告（附件为报告文件）';

CREATE TABLE IF NOT EXISTS sc_return (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  no VARCHAR(32) NOT NULL,
  accept_id BIGINT NOT NULL,
  order_id BIGINT NOT NULL,
  supplier_id BIGINT NOT NULL,
  buyer VARCHAR(64) NOT NULL,
  warehouse_id BIGINT NOT NULL,
  sku_id BIGINT NOT NULL,
  return_type VARCHAR(10) NOT NULL COMMENT 'RETURN/EXCHANGE',
  qty DECIMAL(14,2) NOT NULL,
  reason VARCHAR(300) NOT NULL,
  status VARCHAR(20) NOT NULL,
  handle_way VARCHAR(10) COMMENT 'REISSUE/REFUND',
  handle_note VARCHAR(300),
  outbound_no VARCHAR(32),
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_return_no (no), KEY idx_return_buyer (buyer), KEY idx_return_supplier (supplier_id), KEY idx_return_status (status)
) COMMENT='退换货单';

CREATE TABLE IF NOT EXISTS sc_statement (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  no VARCHAR(32) NOT NULL,
  accept_id BIGINT NOT NULL,
  order_id BIGINT NOT NULL,
  supplier_id BIGINT NOT NULL,
  buyer VARCHAR(64) NOT NULL,
  qty DECIMAL(14,2) NOT NULL,
  amount DECIMAL(16,2) NOT NULL,
  invoice_no VARCHAR(60),
  invoice_amount DECIMAL(16,2),
  status VARCHAR(20) NOT NULL COMMENT 'PENDING_BUYER/PENDING_SUPPLIER/DISPUTED/SUPPLIER_CONFIRMED/SETTLED',
  dispute_reason VARCHAR(300),
  verified_at DATETIME, confirmed_at DATETIME, settled_at DATETIME,
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_stmt_no (no), UNIQUE KEY uk_stmt_accept (accept_id), KEY idx_stmt_buyer (buyer), KEY idx_stmt_supplier (supplier_id)
) COMMENT='对账单';

CREATE TABLE IF NOT EXISTS sc_payable (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  statement_id BIGINT NOT NULL,
  supplier_id BIGINT NOT NULL,
  buyer VARCHAR(64) NOT NULL,
  amount DECIMAL(16,2) NOT NULL,
  status VARCHAR(10) NOT NULL DEFAULT 'UNPAID' COMMENT 'UNPAID/PAID',
  paid_at DATETIME, paid_by VARCHAR(64),
  pay_bank VARCHAR(20) COMMENT '付款支付机构代码',
  pay_ref VARCHAR(60) COMMENT '付款流水号',
  created_at DATETIME,
  UNIQUE KEY uk_pay_stmt (statement_id)
) COMMENT='应付账单（供应商确认对账单后生成，采购方结算时置为已付）';
