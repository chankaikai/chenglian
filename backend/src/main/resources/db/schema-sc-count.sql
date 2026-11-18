-- v1.5 库存盘点
CREATE TABLE IF NOT EXISTS sc_count (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  no VARCHAR(32) NOT NULL,
  warehouse_id BIGINT NOT NULL,
  status VARCHAR(12) NOT NULL DEFAULT 'COUNTING' COMMENT 'COUNTING/DONE',
  remark VARCHAR(300),
  finished_by VARCHAR(64), finished_at DATETIME,
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_count_no (no), KEY idx_count_wh (warehouse_id)
) COMMENT='盘点单（创建时按当前库存做账面快照）';

CREATE TABLE IF NOT EXISTS sc_count_item (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  count_id BIGINT NOT NULL,
  sku_id BIGINT NOT NULL,
  batch_no VARCHAR(40),
  location_id BIGINT,
  book_qty DECIMAL(16,2) NOT NULL,
  actual_qty DECIMAL(16,2),
  diff_qty DECIMAL(16,2),
  note VARCHAR(200),
  KEY idx_ci_count (count_id)
) COMMENT='盘点明细';
