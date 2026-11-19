-- 两步验证备用恢复码（只存 SHA-256，明文仅在生成时显示一次）
CREATE TABLE IF NOT EXISTS sys_user_recovery (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  code_hash CHAR(64) NOT NULL,
  used_at DATETIME NULL,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  KEY idx_rec_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
