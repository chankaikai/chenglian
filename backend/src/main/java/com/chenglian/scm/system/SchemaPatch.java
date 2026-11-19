package com.chenglian.scm.system;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 给已存在的 sys_user 补列（MySQL 的 ADD COLUMN 不支持 IF NOT EXISTS，所以启动时先检查再补）。必须最先执行。 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class SchemaPatch implements ApplicationRunner {

    private final JdbcTemplate jdbc;

    private static final String[][] USER_COLS = {
            {"emp_no", "VARCHAR(32) NULL COMMENT '工号'"},
            {"id_card", "VARCHAR(32) NULL COMMENT '身份证号'"},
            {"gender", "VARCHAR(4) NULL COMMENT 'M男/F女'"},
            {"position", "VARCHAR(64) NULL COMMENT '职位'"},
            {"must_change_pwd", "TINYINT NOT NULL DEFAULT 0 COMMENT '1=必须先改密码'"},
            {"username_changed_at", "DATETIME NULL COMMENT '上次修改个人ID时间'"},
            {"session_ver", "INT NOT NULL DEFAULT 0 COMMENT '单点登录版本'"},
            {"lock_level", "INT NOT NULL DEFAULT 0 COMMENT '连续锁定级别'"},
            {"perm_locked", "TINYINT NOT NULL DEFAULT 0 COMMENT '1=限制登录需管理员重置'"},
            {"twofa_secret", "VARCHAR(64) NULL COMMENT '2FA 密钥'"},
            {"twofa_enabled", "TINYINT NOT NULL DEFAULT 0"},
            {"exit_state", "VARCHAR(10) NULL COMMENT '离职状态：PENDING办理中 LEFT已批准待下载离职表 GONE已销户'"},
            {"force_2fa", "TINYINT NOT NULL DEFAULT 0 COMMENT '1=管理员强制启用2FA'"},
            {"supplier_id", "BIGINT NULL COMMENT '供应商账号所属的供应商'"},
            {"demo_flag", "TINYINT NOT NULL DEFAULT 0 COMMENT '1=演示账号'"},
    };

    private static final String[][] ROLE_COLS = {
            {"base_code", "VARCHAR(40) NULL COMMENT '自定义角色沿用的内置角色'"},
            {"perms", "VARCHAR(300) NULL COMMENT '可见业务模块，逗号分隔'"},
            {"custom", "TINYINT NOT NULL DEFAULT 0 COMMENT '1=自定义角色'"},
    };

    @Override
    public void run(ApplicationArguments args) {
        try {   // 审批转交：给审批步骤补「指定处理人」列
            Integer t = jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='wf_approval_step'", Integer.class);
            Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='wf_approval_step' AND COLUMN_NAME='assignee'", Integer.class);
            if (t != null && t > 0 && (n == null || n == 0)) jdbc.execute("ALTER TABLE wf_approval_step ADD COLUMN assignee VARCHAR(48) NULL COMMENT '转交后的指定处理人'");
        } catch (Exception e) { log.warn("wf_approval_step 补列失败：{}", e.getMessage()); }
        for (String tb : new String[]{"sys_op_log", "sys_login_log"}) {   // 日志表补「IP 归属地」列
            try {
                Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=? AND COLUMN_NAME='ip_region'", Integer.class, tb);
                if (n == null || n == 0) jdbc.execute("ALTER TABLE " + tb + " ADD COLUMN ip_region VARCHAR(100) NULL COMMENT 'IP 归属地'");
            } catch (Exception e) { log.warn("{} 补列失败：{}", tb, e.getMessage()); }
        }
        // 已取消的功能：在线会议、部门文件与交接。清理旧库里遗留的表（不存在则跳过）
        for (String tb : new String[]{"mt_attendee", "mt_meeting", "cloud_handover_notice"}) {
            try { jdbc.execute("DROP TABLE IF EXISTS " + tb); } catch (Exception e) { log.warn("删除旧表 {} 失败：{}", tb, e.getMessage()); }
        }
        for (String[] c : new String[][]{{"pay_bank", "VARCHAR(20) NULL COMMENT '付款支付机构代码'"}, {"pay_ref", "VARCHAR(60) NULL COMMENT '付款流水号'"}}) {   // 应付账单补付款信息
            try {
                Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='sc_payable' AND COLUMN_NAME=?", Integer.class, c[0]);
                if (n == null || n == 0) jdbc.execute("ALTER TABLE sc_payable ADD COLUMN " + c[0] + " " + c[1]);
            } catch (Exception e) { log.warn("sc_payable 补列失败：{}", e.getMessage()); }
        }
        try {   // v1.8 曾按银行记录，现改为支付机构：旧的银行代码统一归为「其他方式」
            jdbc.update("UPDATE sc_payable SET pay_bank='other' WHERE pay_bank IS NOT NULL AND pay_bank NOT IN ('visa','mastercard','unionpay','amex','jcb','discover','diners','maestro','rupay','mir','elo','troy','wechat','alipay','cloudpay','paypal','applepay','googlepay','samsungpay','bank','other')");
        } catch (Exception e) { log.warn("sc_payable 旧付款方式归并失败：{}", e.getMessage()); }
        for (String[] c : ROLE_COLS) {
            Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='sys_role' AND COLUMN_NAME=?", Integer.class, c[0]);
            if (n == null || n == 0) jdbc.execute("ALTER TABLE sys_role ADD COLUMN " + c[0] + " " + c[1]);
        }
        for (String[] c : USER_COLS) {
            Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='sys_user' AND COLUMN_NAME=?",
                    Integer.class, c[0]);
            if (n == null || n == 0) {
                jdbc.execute("ALTER TABLE sys_user ADD COLUMN " + c[0] + " " + c[1]);
                log.info("sys_user 已补列 {}", c[0]);
            }
        }
        jdbc.execute("CREATE TABLE IF NOT EXISTS sys_username_history ("
                + "id BIGINT PRIMARY KEY AUTO_INCREMENT, user_id BIGINT NOT NULL, old_name VARCHAR(48) NOT NULL, "
                + "new_name VARCHAR(48) NOT NULL, changed_at DATETIME NOT NULL, frozen_until DATETIME NOT NULL, "
                + "KEY idx_unh_old (old_name, frozen_until)) COMMENT='个人ID修改历史（旧ID冻结期内不可被他人占用）'");
    }
}
