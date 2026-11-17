-- v1.1 主数据：供应商、资质、物料分类、商品 SPU/SKU、供货关系、仓库、库位、流程规则、公告
CREATE TABLE IF NOT EXISTS bd_supplier (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  code VARCHAR(32) NOT NULL,
  name VARCHAR(100) NOT NULL,
  short_name VARCHAR(40),
  contact VARCHAR(40),
  phone VARCHAR(30),
  email VARCHAR(80),
  address VARCHAR(200),
  tax_no VARCHAR(40),
  bank_name VARCHAR(80),
  bank_account VARCHAR(40),
  coop_status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/SUSPENDED/TERMINATED',
  remark VARCHAR(300),
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_supplier_code (code)
) COMMENT='供应商档案';

CREATE TABLE IF NOT EXISTS bd_supplier_qual (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  supplier_id BIGINT NOT NULL,
  qual_name VARCHAR(80) NOT NULL COMMENT '资质名称，如营业执照、ISO9001',
  qual_no VARCHAR(60),
  valid_to DATE,
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
  review_comment VARCHAR(300),
  reviewer VARCHAR(64),
  reviewed_at DATETIME,
  remark VARCHAR(300),
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  KEY idx_qual_supplier (supplier_id)
) COMMENT='供应商资质';

CREATE TABLE IF NOT EXISTS bd_category (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  code VARCHAR(32) NOT NULL,
  name VARCHAR(60) NOT NULL,
  parent_id BIGINT,
  attr_template VARCHAR(300) COMMENT '属性模板，逗号分隔，如 电压,功率,颜色',
  sort_no INT NOT NULL DEFAULT 0,
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_category_code (code)
) COMMENT='商品分类';

CREATE TABLE IF NOT EXISTS bd_spu (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  code VARCHAR(32) NOT NULL,
  name VARCHAR(100) NOT NULL,
  category_id BIGINT,
  brand VARCHAR(60),
  base_unit VARCHAR(16) NOT NULL DEFAULT '件' COMMENT '基础计量单位',
  attrs VARCHAR(500) COMMENT '分类属性值，如 电压=220V；功率=1kW',
  description VARCHAR(500),
  status VARCHAR(16) NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/DISABLED/PENDING/OBSOLETE',
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_spu_code (code)
) COMMENT='商品 SPU';

CREATE TABLE IF NOT EXISTS bd_sku (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  code VARCHAR(40) NOT NULL,
  spu_id BIGINT NOT NULL,
  spec VARCHAR(120) COMMENT '规格，如 红色/XL',
  unit VARCHAR(16) NOT NULL DEFAULT '件',
  pack_unit VARCHAR(16) COMMENT '包装单位，如 箱',
  pack_ratio INT COMMENT '包装换算：1 包装单位 = N 个计量单位，如 1箱=24件',
  ref_price DECIMAL(14,4) COMMENT '参考价',
  status VARCHAR(16) NOT NULL DEFAULT 'ENABLED',
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_sku_code (code),
  KEY idx_sku_spu (spu_id)
) COMMENT='商品 SKU';

CREATE TABLE IF NOT EXISTS bd_sku_supplier (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  sku_id BIGINT NOT NULL,
  supplier_id BIGINT NOT NULL,
  supplier_sku_code VARCHAR(60) COMMENT '供应商自己的商品编码',
  moq DECIMAL(14,2) COMMENT '最小起订量',
  lead_days INT COMMENT '供货周期（天）',
  price DECIMAL(14,4) COMMENT '协议价',
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_sku_supplier (sku_id, supplier_id)
) COMMENT='SKU 供货关系';

CREATE TABLE IF NOT EXISTS bd_warehouse (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  code VARCHAR(32) NOT NULL,
  name VARCHAR(60) NOT NULL,
  address VARCHAR(200),
  manager_id BIGINT COMMENT '负责人（sys_user.id）',
  status VARCHAR(16) NOT NULL DEFAULT 'ENABLED',
  remark VARCHAR(300),
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_wh_code (code)
) COMMENT='仓库';

CREATE TABLE IF NOT EXISTS bd_location (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  warehouse_id BIGINT NOT NULL,
  code VARCHAR(32) NOT NULL,
  name VARCHAR(60),
  status VARCHAR(16) NOT NULL DEFAULT 'ENABLED',
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_loc (warehouse_id, code)
) COMMENT='库位';

CREATE TABLE IF NOT EXISTS sc_flow_rule (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  biz_type VARCHAR(16) NOT NULL COMMENT 'ORDER/SHIP/ACCEPT/RETURN/STATEMENT',
  need_approval TINYINT NOT NULL DEFAULT 0 COMMENT '是否需要审批',
  amount_threshold DECIMAL(16,2) NOT NULL DEFAULT 0 COMMENT '金额达到该值才审批（0=一律）',
  approver_role VARCHAR(32) NOT NULL DEFAULT 'ADMIN',
  node_desc VARCHAR(300) COMMENT '流程节点说明',
  enabled TINYINT NOT NULL DEFAULT 1,
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_flow_biz (biz_type)
) COMMENT='流程配置';

CREATE TABLE IF NOT EXISTS sys_notice (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  title VARCHAR(120) NOT NULL,
  content TEXT,
  target_role VARCHAR(32) COMMENT '空=全员，否则只发给该角色',
  pinned TINYINT NOT NULL DEFAULT 0,
  status VARCHAR(16) NOT NULL DEFAULT 'PUBLISHED' COMMENT 'PUBLISHED/OFFLINE',
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0
) COMMENT='公告';

INSERT IGNORE INTO sc_flow_rule (biz_type, need_approval, amount_threshold, approver_role, node_desc, enabled, created_by, created_at) VALUES
 ('ORDER', 1, 50000, 'ADMIN', '采购订单：金额达到阈值时由系统管理员审批，通过后发给供应商接单', 1, 'system', NOW()),
 ('SHIP', 1, 0, 'WH_ADMIN', '发货申请：由仓储物流管理员审核后才能发运', 1, 'system', NOW()),
 ('ACCEPT', 0, 0, 'BUYER', '收货验收：采购方验收，验收后自动生成对账单', 1, 'system', NOW()),
 ('RETURN', 1, 0, 'ADMIN', '退换货：申请后由系统管理员审批，再由供应商确认', 1, 'system', NOW()),
 ('STATEMENT', 0, 0, 'ADMIN', '对账：采购方核对后生成应付账单，供应商确认后结算', 1, 'system', NOW());
