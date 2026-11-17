package com.chenglian.scm.chat;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 群组空间建表。v0.11 的简易聊天表（chat_group/chat_msg/旧 chat_member）结构不同，检测到就先清掉。 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
@RequiredArgsConstructor
public class ChatSchema implements ApplicationRunner {

    private final JdbcTemplate db;

    @Override
    public void run(ApplicationArguments args) {
        Integer legacy = db.queryForObject("SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='chat_member'", Integer.class);
        Integer hasNew = db.queryForObject("SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='chat_member' AND COLUMN_NAME='conversation_id'", Integer.class);
        if (legacy != null && legacy > 0 && (hasNew == null || hasNew == 0)) {
            db.execute("DROP TABLE IF EXISTS chat_member");
            db.execute("DROP TABLE IF EXISTS chat_group");
            db.execute("DROP TABLE IF EXISTS chat_msg");
            log.info("已清理 v0.11 的简易聊天表");
        }
        String[] ddl = {
            "CREATE TABLE IF NOT EXISTS chat_conversation (id BIGINT PRIMARY KEY AUTO_INCREMENT, conv_type VARCHAR(10) NOT NULL, kind VARCHAR(10) NULL COMMENT 'DEPT部门群/MGMT管理层群/MANAGER经理主管群', ref_id BIGINT NULL, title VARCHAR(100) NULL, direct_key VARCHAR(50) NULL, last_message_id BIGINT NULL, last_message_at DATETIME NULL, announcement TEXT NULL, announcement_at DATETIME NULL, announcement_by VARCHAR(50) NULL, avatar_file_id BIGINT NULL, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, UNIQUE KEY uk_chat_conv_ref(kind,ref_id), UNIQUE KEY uk_chat_conv_direct(direct_key))",
            "CREATE TABLE IF NOT EXISTS chat_member (conversation_id BIGINT NOT NULL, user_id BIGINT NOT NULL, joined_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, first_visible_id BIGINT NOT NULL DEFAULT 0, last_read_id BIGINT NOT NULL DEFAULT 0, left_at DATETIME NULL, nickname VARCHAR(30) NULL, remark VARCHAR(50) NULL, pinned TINYINT NOT NULL DEFAULT 0, ann_seen_at DATETIME NULL, PRIMARY KEY(conversation_id,user_id), INDEX idx_chat_member_user(user_id,left_at))",
            "CREATE TABLE IF NOT EXISTS chat_file (id BIGINT PRIMARY KEY AUTO_INCREMENT, sha256 CHAR(64) NOT NULL, file_path VARCHAR(300) NOT NULL, thumb_path VARCHAR(300) NULL, ext VARCHAR(10) NOT NULL, mime VARCHAR(100) NOT NULL, size_bytes BIGINT NOT NULL, ref_count INT NOT NULL DEFAULT 0, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, UNIQUE KEY uk_chat_file_sha(sha256))",
            "CREATE TABLE IF NOT EXISTS chat_message (id BIGINT PRIMARY KEY AUTO_INCREMENT, conversation_id BIGINT NOT NULL, sender_id BIGINT NULL, msg_type VARCHAR(10) NOT NULL, content TEXT NULL, file_id BIGINT NULL, client_msg_id VARCHAR(50) NULL, quote_id BIGINT NULL, status VARCHAR(12) NOT NULL DEFAULT 'NORMAL', created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, UNIQUE KEY uk_chat_msg_client(sender_id,client_msg_id), INDEX idx_chat_msg_conv(conversation_id,id), INDEX idx_chat_msg_sender(conversation_id,sender_id,status))",
            "CREATE TABLE IF NOT EXISTS chat_favorite (id BIGINT PRIMARY KEY AUTO_INCREMENT, user_id BIGINT NOT NULL, message_id BIGINT NOT NULL, fav_type VARCHAR(10) NOT NULL, title VARCHAR(200) NOT NULL, snapshot TEXT NULL, file_id BIGINT NULL, source_name VARCHAR(100) NULL, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, UNIQUE KEY uk_chat_fav(user_id,message_id), INDEX idx_chat_fav_user(user_id,id))",
            "CREATE TABLE IF NOT EXISTS chat_draft (user_id BIGINT NOT NULL, conversation_id BIGINT NOT NULL, content TEXT NULL, updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, PRIMARY KEY(user_id,conversation_id))",
            "CREATE TABLE IF NOT EXISTS chat_message_hidden (user_id BIGINT NOT NULL, message_id BIGINT NOT NULL, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY(user_id,message_id))",
            "CREATE TABLE IF NOT EXISTS chat_mute (conversation_id BIGINT NOT NULL, user_id BIGINT NOT NULL, muted_by BIGINT NOT NULL, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY(conversation_id,user_id))"
        };
        for (String s : ddl) db.execute(s);
        // v0.24：禁言可设时长，到期自动解除（until_at 为空表示永久）
        Integer has = db.queryForObject("SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='chat_mute' AND COLUMN_NAME='until_at'", Integer.class);
        if (has == null || has == 0) db.execute("ALTER TABLE chat_mute ADD COLUMN until_at DATETIME NULL");
    }
}
