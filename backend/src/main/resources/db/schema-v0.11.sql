-- v0.11：云盘、聊天
CREATE TABLE IF NOT EXISTS cl_node (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  space VARCHAR(10) NOT NULL COMMENT 'PERSONAL个人空间/COMPANY公司空间',
  parent_id BIGINT NOT NULL DEFAULT 0,
  name VARCHAR(200) NOT NULL,
  is_folder TINYINT NOT NULL DEFAULT 0,
  owner VARCHAR(64) NOT NULL,
  stored_name VARCHAR(80), file_size BIGINT DEFAULT 0,
  current_ver INT NOT NULL DEFAULT 1,
  editing_by VARCHAR(64), editing_at DATETIME,
  created_at DATETIME NOT NULL, updated_at DATETIME,
  deleted TINYINT NOT NULL DEFAULT 0,
  KEY idx_cl_parent (space, parent_id, owner)
) COMMENT='云盘文件/文件夹';
CREATE TABLE IF NOT EXISTS cl_version (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  node_id BIGINT NOT NULL, ver INT NOT NULL,
  stored_name VARCHAR(80) NOT NULL, file_size BIGINT DEFAULT 0,
  saved_by VARCHAR(64), saved_at DATETIME NOT NULL, note VARCHAR(200),
  KEY idx_clv_node (node_id, ver)
) COMMENT='云盘文件版本';
CREATE TABLE IF NOT EXISTS cl_share (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  node_id BIGINT NOT NULL, username VARCHAR(64) NOT NULL, can_edit TINYINT NOT NULL DEFAULT 0,
  shared_by VARCHAR(64), created_at DATETIME NOT NULL,
  UNIQUE KEY uk_cls (node_id, username)
) COMMENT='云盘分享';

