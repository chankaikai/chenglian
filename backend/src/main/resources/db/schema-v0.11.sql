-- v0.11：云盘、聊天、会议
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

CREATE TABLE IF NOT EXISTS mt_meeting (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  title VARCHAR(200) NOT NULL, start_at DATETIME NOT NULL, end_at DATETIME NOT NULL,
  place VARCHAR(200), link VARCHAR(500), agenda VARCHAR(2000), minutes TEXT,
  organizer VARCHAR(64) NOT NULL, status VARCHAR(12) NOT NULL DEFAULT 'SCHEDULED',
  remind_sent TINYINT NOT NULL DEFAULT 0, created_at DATETIME NOT NULL,
  KEY idx_mt_start (start_at)
) COMMENT='会议';
CREATE TABLE IF NOT EXISTS mt_attendee (
  meeting_id BIGINT NOT NULL, username VARCHAR(64) NOT NULL, reply VARCHAR(10) NOT NULL DEFAULT 'PENDING',
  PRIMARY KEY (meeting_id, username), KEY idx_mta_user (username)
) COMMENT='会议参与人';
