-- v0.22：主管查看在职下属云空间的访问记录（审计用）
CREATE TABLE IF NOT EXISTS cloud_view_log (
  id BIGINT PRIMARY KEY AUTO_INCREMENT, viewer_id BIGINT NOT NULL, owner_id BIGINT NOT NULL, folder_id BIGINT NULL, file_id BIGINT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, INDEX idx_cvl_owner(owner_id, created_at)
);
