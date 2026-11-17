-- 澄链供应链协同管理系统 v0.1 初始化脚本（MySQL 8）
CREATE DATABASE IF NOT EXISTS chenglian DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE chenglian;
SET NAMES utf8mb4;

-- ---------- 系统管理 ----------
CREATE TABLE IF NOT EXISTS sys_dept (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  name VARCHAR(64) NOT NULL COMMENT '部门名称',
  parent_id BIGINT NOT NULL DEFAULT 0,
  sort_no INT NOT NULL DEFAULT 0,
  status TINYINT NOT NULL DEFAULT 1 COMMENT '1启用 0禁用',
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0
) COMMENT='部门';

CREATE TABLE IF NOT EXISTS sys_role (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  code VARCHAR(48) NOT NULL UNIQUE COMMENT '角色代码',
  name VARCHAR(64) NOT NULL COMMENT '角色名称',
  description VARCHAR(255),
  data_scope VARCHAR(16) NOT NULL DEFAULT 'SELF' COMMENT 'SELF个人 DEPT部门 COMPANY公司 CUSTOM自定义',
  status TINYINT NOT NULL DEFAULT 1,
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0
) COMMENT='角色';

CREATE TABLE IF NOT EXISTS sys_user (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  username VARCHAR(48) NOT NULL UNIQUE,
  password VARCHAR(100) NOT NULL,
  real_name VARCHAR(64) NOT NULL,
  phone VARCHAR(32),
  email VARCHAR(100),
  dept_id BIGINT,
  status TINYINT NOT NULL DEFAULT 1 COMMENT '1启用 0禁用',
  login_fail_count INT NOT NULL DEFAULT 0,
  locked_until DATETIME,
  last_login_at DATETIME,
  last_login_ip VARCHAR(64),
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0
) COMMENT='用户';

CREATE TABLE IF NOT EXISTS sys_user_role (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  role_id BIGINT NOT NULL,
  UNIQUE KEY uk_user_role (user_id, role_id)
) COMMENT='用户角色关系';

CREATE TABLE IF NOT EXISTS sys_login_log (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  username VARCHAR(48),
  success TINYINT NOT NULL,
  message VARCHAR(255),
  ip VARCHAR(64),
  ip_region VARCHAR(100) COMMENT 'IP 归属地',
  created_at DATETIME NOT NULL,
  KEY idx_login_time (created_at)
) COMMENT='登录日志';

CREATE TABLE IF NOT EXISTS sys_op_log (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  username VARCHAR(48),
  http_method VARCHAR(10),
  uri VARCHAR(255),
  action VARCHAR(128),
  request_body TEXT,
  ip VARCHAR(64),
  ip_region VARCHAR(100) COMMENT 'IP 归属地',
  success TINYINT NOT NULL DEFAULT 1,
  cost_ms INT,
  created_at DATETIME NOT NULL,
  KEY idx_op_time (created_at),
  KEY idx_op_user (username)
) COMMENT='操作日志（含敏感操作）';

-- 单据号流水：按 单据前缀 + 日期 递增，例如 PR20261106001
CREATE TABLE IF NOT EXISTS sys_doc_seq (
  prefix VARCHAR(16) NOT NULL,
  biz_date CHAR(8) NOT NULL,
  current_no INT NOT NULL DEFAULT 0,
  PRIMARY KEY (prefix, biz_date)
) COMMENT='单据编号流水';

-- ---------- 种子数据：4 个角色 ----------
INSERT IGNORE INTO sys_role (code, name, description, data_scope, created_by, created_at, updated_by, updated_at) VALUES
('ADMIN','系统管理员','用户权限、基础数据、流程配置、安全审计、系统监控','COMPANY','system',NOW(),'system',NOW()),
('BUYER','采购方','需求发布、报价选择、下订单、验收、对账','COMPANY','system',NOW(),'system',NOW()),
('SUPPLIER','供应商','查看需求、报价、接单、生产反馈、发货、对账确认','CUSTOM','system',NOW(),'system',NOW()),
('WH_ADMIN','仓储物流管理员','出入库、库存、盘点、物流调度、异常处理','COMPANY','system',NOW(),'system',NOW());

INSERT IGNORE INTO sys_dept (id, name, parent_id, sort_no, created_by, created_at, updated_by, updated_at) VALUES
(1,'澄链',0,0,'system',NOW(),'system',NOW()),
(2,'采购部',1,1,'system',NOW(),'system',NOW()),
(3,'仓储物流部',1,2,'system',NOW(),'system',NOW()),
(4,'供应商',1,3,'system',NOW(),'system',NOW()),
(5,'系统管理部',1,4,'system',NOW(),'system',NOW());
