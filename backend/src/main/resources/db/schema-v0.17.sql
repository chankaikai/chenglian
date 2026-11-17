-- v0.17：站内信（邮件）。一封邮件发给 N 个收件人 = N 个会话（互不可见），同一次发送共用 batch_id；回复只在发件人与该收件人之间。
CREATE TABLE IF NOT EXISTS mail_thread (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  batch_id VARCHAR(40) NOT NULL,
  subject VARCHAR(200) NOT NULL,
  kind VARCHAR(10) NOT NULL DEFAULT 'MAIL' COMMENT 'MAIL 普通 / BROADCAST 管理员群发',
  sender_id BIGINT NOT NULL,
  recipient_id BIGINT NOT NULL,
  created_at DATETIME NOT NULL,
  last_at DATETIME NOT NULL,
  sender_unread INT NOT NULL DEFAULT 0,
  recipient_unread INT NOT NULL DEFAULT 0,
  sender_del TINYINT NOT NULL DEFAULT 0,
  recipient_del TINYINT NOT NULL DEFAULT 0,
  sender_star TINYINT NOT NULL DEFAULT 0,
  recipient_star TINYINT NOT NULL DEFAULT 0,
  reply_count INT NOT NULL DEFAULT 0 COMMENT '收件人的回复条数',
  KEY idx_mt_rcpt (recipient_id, recipient_del, last_at),
  KEY idx_mt_send (sender_id, sender_del, last_at),
  KEY idx_mt_batch (batch_id)
) COMMENT='站内信会话';

CREATE TABLE IF NOT EXISTS mail_message (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  thread_id BIGINT NOT NULL,
  sender_id BIGINT NOT NULL,
  body TEXT NOT NULL,
  created_at DATETIME NOT NULL,
  KEY idx_mm_thread (thread_id, id)
) COMMENT='站内信消息（首封与回复）';

CREATE TABLE IF NOT EXISTS mail_attachment (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  message_id BIGINT NULL COMMENT 'NULL = 已上传、尚未随邮件发出',
  uploader_id BIGINT NOT NULL,
  name VARCHAR(255) NOT NULL,
  ext VARCHAR(16) NOT NULL,
  size_bytes BIGINT NOT NULL,
  chat_file_id BIGINT NOT NULL,
  created_at DATETIME NOT NULL,
  KEY idx_ma_msg (message_id),
  KEY idx_ma_up (uploader_id, message_id)
) COMMENT='站内信附件（文件内容与聊天/云上云共用去重存储）';
