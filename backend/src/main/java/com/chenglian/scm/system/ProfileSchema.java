package com.chenglian.scm.system;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 个人信息扩展（国别、省市县、住址、籍贯、银行卡、头像）。 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 6)
@RequiredArgsConstructor
public class ProfileSchema implements ApplicationRunner {
    private final JdbcTemplate db;

    @Override
    public void run(ApplicationArguments args) {
        db.execute("CREATE TABLE IF NOT EXISTS sys_user_profile (user_id BIGINT PRIMARY KEY, country_code VARCHAR(8) NULL, country_name VARCHAR(80) NULL, "
                + "province VARCHAR(80) NULL, city VARCHAR(80) NULL, county VARCHAR(80) NULL, address VARCHAR(200) NULL, native_place VARCHAR(100) NULL, "
                + "bank_name VARCHAR(100) NULL, bank_card VARCHAR(40) NULL, avatar_file_id BIGINT NULL, done TINYINT NOT NULL DEFAULT 0, "
                + "updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP)");
    }
}
