-- v0.18：Nexus 回收站。被删除的文件/文件夹的 folder_id/parent_id 置为 -1（不出现在任何目录里，但仍计入云上云容量），原位置记在这里。
CREATE TABLE IF NOT EXISTS nexus_trash (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  kind CHAR(1) NOT NULL COMMENT 'F 文件 / D 文件夹',
  item_id BIGINT NOT NULL,
  orig_parent BIGINT NULL,
  orig_name VARCHAR(150) NOT NULL,
  deleted_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_trash_item (kind, item_id),
  KEY idx_trash_user (user_id, deleted_at)
) COMMENT='Nexus 回收站';
