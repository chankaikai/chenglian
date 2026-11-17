-- 审批步骤（审批中心）
CREATE TABLE IF NOT EXISTS wf_approval_step (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  doc_type VARCHAR(24) NOT NULL COMMENT 'ORDER/RETURN/STATEMENT 等',
  doc_id BIGINT NOT NULL,
  doc_no VARCHAR(40) NOT NULL,
  round_no INT NOT NULL DEFAULT 1,
  seq INT NOT NULL,
  node_name VARCHAR(64) NOT NULL,
  role_code VARCHAR(48) NOT NULL,
  reason VARCHAR(128) COMMENT '触发该节点的原因（条件分支说明）',
  status VARCHAR(16) NOT NULL COMMENT 'WAITING/PENDING/APPROVED/REJECTED/SKIPPED',
  submitter VARCHAR(64) NOT NULL,
  approver VARCHAR(64),
  approver_name VARCHAR(64),
  comment VARCHAR(500),
  acted_at DATETIME,
  created_at DATETIME NOT NULL,
  KEY idx_wf_doc (doc_type, doc_id),
  KEY idx_wf_todo (status, role_code)
) COMMENT='审批步骤';

-- 通用附件（照片、质检报告、回单等）
CREATE TABLE IF NOT EXISTS sys_attachment (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  biz_type VARCHAR(32) NOT NULL COMMENT '业务类型 SHIPMENT/ACCEPT/QC/RETURN/...',
  biz_id BIGINT NOT NULL,
  file_name VARCHAR(255) NOT NULL,
  stored_name VARCHAR(100) NOT NULL,
  content_type VARCHAR(100),
  file_size BIGINT NOT NULL DEFAULT 0,
  created_by VARCHAR(64), created_at DATETIME, updated_by VARCHAR(64), updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  KEY idx_att_biz (biz_type, biz_id)
) COMMENT='附件';
