package com.chenglian.scm.ops;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** sys_config 键值配置，读取带 10 秒缓存（改动后立即失效） */
@Component
@RequiredArgsConstructor
public class OpsConfig {

    private final JdbcTemplate jdbc;
    private final Map<String, String[]> cache = new ConcurrentHashMap<>();   // k -> {value, loadedAtMs}

    public String get(String k, String def) {
        String[] c = cache.get(k);
        if (c != null && System.currentTimeMillis() - Long.parseLong(c[1]) < 10_000) return c[0];
        List<String> r;
        try {
            r = jdbc.queryForList("SELECT v FROM sys_config WHERE k=?", String.class, k);
        } catch (Exception e) {
            return c != null ? c[0] : def;   // 表还没建好或库暂不可用时用旧值/默认值，不能让所有请求跟着失败
        }
        String v = r.isEmpty() ? def : r.get(0);
        cache.put(k, new String[]{v, String.valueOf(System.currentTimeMillis())});
        return v;
    }

    public boolean on(String k, boolean def) {
        return "1".equals(get(k, def ? "1" : "0"));
    }

    public int num(String k, int def) {
        try {
            return Integer.parseInt(get(k, String.valueOf(def)));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    public void set(String k, String v, String user) {
        jdbc.update("INSERT INTO sys_config (k,v,updated_by,updated_at) VALUES (?,?,?,NOW()) ON DUPLICATE KEY UPDATE v=VALUES(v), updated_by=VALUES(updated_by), updated_at=VALUES(updated_at)", k, v, user);
        cache.remove(k);
    }
}
