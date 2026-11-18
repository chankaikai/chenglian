-- v1.6 系统配置、IP 白名单、数据备份记录
CREATE TABLE IF NOT EXISTS sys_config (
  k VARCHAR(64) PRIMARY KEY,
  v VARCHAR(200) NOT NULL,
  remark VARCHAR(200),
  updated_by VARCHAR(64), updated_at DATETIME
) COMMENT='系统配置（键值）';

CREATE TABLE IF NOT EXISTS sys_ip_whitelist (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  cidr VARCHAR(64) NOT NULL COMMENT '单个 IP 或 IPv4 CIDR，如 10.0.0.0/24',
  remark VARCHAR(100),
  enabled TINYINT NOT NULL DEFAULT 1,
  created_by VARCHAR(64), created_at DATETIME,
  UNIQUE KEY uk_wl_cidr (cidr)
) COMMENT='IP 白名单';

CREATE TABLE IF NOT EXISTS sys_backup (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  file_name VARCHAR(80) NOT NULL,
  kind VARCHAR(12) NOT NULL COMMENT 'AUTO/MANUAL/PRE_RESTORE',
  size_bytes BIGINT NOT NULL DEFAULT 0,
  table_count INT NOT NULL DEFAULT 0,
  row_count BIGINT NOT NULL DEFAULT 0,
  created_by VARCHAR(64), created_at DATETIME,
  UNIQUE KEY uk_backup_file (file_name)
) COMMENT='数据备份记录（文件在上传目录 backups/ 下，仅含数据库，不含上传的附件文件）';

INSERT IGNORE INTO sys_config (k, v, remark, updated_at) VALUES
 ('ip_whitelist_enabled', '0', '启用 IP 白名单（只允许名单内的 IP 访问系统，本机回环地址始终放行）', NOW()),
 ('backup_auto', '1', '每天 02:00 自动备份数据库', NOW()),
 ('backup_keep', '7', '自动备份保留份数', NOW()),
 ('slow_ms', '1000', '慢接口阈值（毫秒），超过记入慢接口列表', NOW());
