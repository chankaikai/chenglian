-- v0.19：Nexus 共享协同编辑。共享期间，表格/文档的最新内容以这里为准（owner 随时可「保存到文件」写回云上云文件）。
CREATE TABLE IF NOT EXISTS nexus_share (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  token CHAR(32) NOT NULL UNIQUE,
  file_id BIGINT NOT NULL UNIQUE,
  owner_id BIGINT NOT NULL,
  mode VARCHAR(8) NOT NULL DEFAULT 'EDIT' COMMENT 'EDIT 可编辑 / VIEW 仅查看',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) COMMENT='Nexus 共享链接';

CREATE TABLE IF NOT EXISTS nexus_collab (
  file_id BIGINT PRIMARY KEY,
  kind VARCHAR(8) NOT NULL COMMENT 'SHEET / DOC',
  data LONGTEXT NOT NULL,
  version BIGINT NOT NULL DEFAULT 1,
  updated_by VARCHAR(64) NULL,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) COMMENT='共享文档当前内容';

CREATE TABLE IF NOT EXISTS nexus_collab_log (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  file_id BIGINT NOT NULL,
  version BIGINT NOT NULL,
  user_name VARCHAR(64) NOT NULL,
  patch MEDIUMTEXT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_collab_log (file_id, version)
) COMMENT='表格共享编辑的单元格修改记录（只保留最近一批）';
