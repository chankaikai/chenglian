-- v0.9：站内信、待办超时提醒记录
CREATE TABLE IF NOT EXISTS sys_message (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  username VARCHAR(64) NOT NULL,
  title VARCHAR(200) NOT NULL,
  content VARCHAR(1000),
  level VARCHAR(8) NOT NULL DEFAULT 'INFO',
  doc_type VARCHAR(32), doc_id BIGINT, doc_no VARCHAR(40),
  read_flag TINYINT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL,
  KEY idx_msg_user (username, read_flag, id)
) COMMENT='站内信';

CREATE TABLE IF NOT EXISTS wf_remind (
  step_id BIGINT PRIMARY KEY,
  level TINYINT NOT NULL DEFAULT 0 COMMENT '1=已提醒处理人 2=已升级上级',
  updated_at DATETIME
) COMMENT='审批超时提醒进度';
