-- v0.20：云上云文件/文件夹分享链接（需登录；可设提取码与有效期）
CREATE TABLE IF NOT EXISTS cloud_share (
  id BIGINT PRIMARY KEY AUTO_INCREMENT, token CHAR(32) NOT NULL UNIQUE, owner_id BIGINT NOT NULL,
  kind VARCHAR(8) NOT NULL, target_id BIGINT NOT NULL, pwd VARCHAR(8) NULL, expire_at DATETIME NULL,
  views INT NOT NULL DEFAULT 0, saves INT NOT NULL DEFAULT 0, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_cloud_share_owner(owner_id)
);
