package com.chenglian.scm.system.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 彻底删除用户：释放账号、手机号、证件号、工号，避免新旧人员信息重叠。
 * 历史单据和审计记录存的是账号文字，保持原样；删除前把账号和姓名存档，方便以后查是谁。
 */
@Service
public class UserPurgeService {

    private static final String[] TABLES = {"sys_user_role", "sys_user_profile", "sys_user_recovery", "sys_user_ui", "sys_user_workbench", "cloud_quota", "cloud_release_queue",
            "cloud_folder", "chat_member", "chat_favorite", "chat_draft", "chat_message_hidden", "chat_mute"};

    private final JdbcTemplate jdbc;

    public UserPurgeService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public int cloudFiles(long id) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM cloud_file WHERE user_id=?", Integer.class, id);
        return n == null ? 0 : n;
    }

    /** 直接删除（调用方负责各项前置检查）。 */
    public void purge(long id, String by) {
        List<Map<String, Object>> l = jdbc.queryForList("SELECT username, real_name FROM sys_user WHERE id=?", id);
        if (l.isEmpty()) return;
        jdbc.execute("CREATE TABLE IF NOT EXISTS sys_user_deleted (id BIGINT PRIMARY KEY, username VARCHAR(100) NOT NULL, real_name VARCHAR(100) NULL, "
                + "deleted_by VARCHAR(64) NOT NULL, deleted_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO sys_user_deleted(id,username,real_name,deleted_by) VALUES(?,?,?,?) ON DUPLICATE KEY UPDATE deleted_at=NOW()",
                id, l.get(0).get("username"), l.get(0).get("real_name"), by);
        for (String t : TABLES) {
            try {
                jdbc.update("DELETE FROM " + t + " WHERE user_id=?", id);
            } catch (Exception ignored) {
                // 该表在当前库里不存在或结构不同，跳过
            }
        }
        jdbc.update("DELETE FROM sys_user WHERE id=?", id);
    }

    /** 已销户（离职/辞退/开除办完）且云上云已清空的用户，自动删除。返回删除人数。 */
    public int purgeGoneClean() {
        int n = 0;
        for (Long id : jdbc.queryForList("SELECT id FROM sys_user WHERE exit_state='GONE'", Long.class)) {
            if (cloudFiles(id) == 0) {
                purge(id, "system");
                n++;
            }
        }
        return n;
    }
}
