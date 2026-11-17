-- v0.16：离职用户云空间交接提醒（stage 1=首次通知 2=最后一天提醒）
CREATE TABLE IF NOT EXISTS cloud_handover_notice (
  user_id BIGINT NOT NULL, stage TINYINT NOT NULL, notified_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (user_id, stage)
);
