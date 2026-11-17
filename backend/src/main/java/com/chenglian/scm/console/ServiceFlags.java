package com.chenglian.scm.console;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/** 系统开关（命令提示框使用）：登录服务、云服务、聊天服务、演示数据、初始化状态。存在 sys_flag 表，短时间缓存。 */
@Component
public class ServiceFlags {

    public static final String SERVICE_ALL = "service_all";
    public static final String CLOUD = "cloud";
    public static final String CHAT = "chat";
    public static final String DEMO_OFF = "demo_off";
    public static final String OOBE_STATE = "oobe_state";

    private final JdbcTemplate db;
    private final ConcurrentHashMap<String, String> cache = new ConcurrentHashMap<>();
    private volatile long loadedAt = 0;
    private volatile boolean tableReady = false;

    public ServiceFlags(JdbcTemplate db) {
        this.db = db;
    }

    private void ensureTable() {
        if (tableReady) return;
        db.execute("CREATE TABLE IF NOT EXISTS sys_flag (k VARCHAR(40) PRIMARY KEY, v VARCHAR(200) NOT NULL, updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP)");
        tableReady = true;
    }

    private void reload() {
        ensureTable();
        cache.clear();
        for (var r : db.queryForList("SELECT k,v FROM sys_flag")) cache.put(String.valueOf(r.get("k")), String.valueOf(r.get("v")));
        loadedAt = System.currentTimeMillis();
    }

    public String get(String key, String def) {
        try {
            if (System.currentTimeMillis() - loadedAt > 3000) reload();
        } catch (RuntimeException e) {
            return def;
        }
        return cache.getOrDefault(key, def);
    }

    public void set(String key, String value) {
        ensureTable();
        db.update("INSERT INTO sys_flag(k,v) VALUES(?,?) ON DUPLICATE KEY UPDATE v=VALUES(v)", key, value);
        cache.put(key, value);
    }

    public void remove(String key) {
        ensureTable();
        db.update("DELETE FROM sys_flag WHERE k=?", key);
        cache.remove(key);
    }

    /** 开关类标志：未设置时默认开启 */
    public boolean on(String key) {
        return !"0".equals(get(key, "1"));
    }

    public static boolean isAdmin(List<String> roles) {
        return roles != null && roles.contains("ADMIN");
    }
}
