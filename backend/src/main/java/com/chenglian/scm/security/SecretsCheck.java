package com.chenglian.scm.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 启动时检查是否还在用出厂默认密钥/口令。默认只在日志里告警；
 * 设置环境变量 SCM_STRICT=true（生产建议）后，仍使用默认值则拒绝启动。
 */
@Component
public class SecretsCheck implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(SecretsCheck.class);

    @Value("${scm.jwt.secret}") private String jwt;
    @Value("${scm.admin.initial-password}") private String adminPwd;
    @Value("${spring.datasource.password:}") private String dbPwd;
    @Value("${spring.data.redis.password:}") private String redisPwd;
    @Value("${scm.strict:false}") private boolean strict;

    @Override
    public void run(ApplicationArguments args) {
        List<String> bad = new ArrayList<>();
        if (jwt.contains("default-secret")) bad.add("JWT_SECRET");
        if ("admin123".equals(adminPwd)) bad.add("ADMIN_PASSWORD");
        if ("chenglian123".equals(dbPwd)) bad.add("DB_PASSWORD");
        if ("chenglian-redis".equals(redisPwd)) bad.add("REDIS_PASSWORD");
        if (bad.isEmpty()) return;
        String msg = "仍在使用出厂默认值：" + String.join("、", bad) + "。正式部署前请在 .env 里改掉。";
        if (strict) throw new IllegalStateException(msg + "（SCM_STRICT=true，拒绝启动）");
        log.warn("【安全提醒】{}", msg);
    }
}
