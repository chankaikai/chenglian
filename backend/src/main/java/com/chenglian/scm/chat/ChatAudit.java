package com.chenglian.scm.chat;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 群组空间的敏感操作（查看完整手机号、下载文件、禁言）写入操作日志。 */
@Component
public class ChatAudit {
    private final JdbcTemplate db;

    public ChatAudit(JdbcTemplate db) {
        this.db = db;
    }

    public void log(Long userId, String action, String resource, long resourceId, String detail) {
        String name = userId == null ? null : db.queryForList("SELECT username FROM sys_user WHERE id=?", String.class, userId).stream().findFirst().orElse(null);
        db.update("INSERT INTO sys_op_log(username,http_method,uri,action,request_body,success,created_at) VALUES(?,?,?,?,?,1,NOW())",
                name, action, "/chat/" + resource.toLowerCase() + "/" + resourceId, "群组空间：" + detail, detail);
    }

    public static String maskPhone(String phone) {
        if (phone == null || phone.length() < 7) return phone == null ? "" : phone;
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }
}
