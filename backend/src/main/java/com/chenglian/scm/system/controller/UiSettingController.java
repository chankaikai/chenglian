package com.chenglian.scm.system.controller;

import com.chenglian.scm.common.Result;
import com.chenglian.scm.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 每个账号自己的界面语言与主题（含自定义主题），换设备登录后保持一致。 */
@RestController
@RequestMapping("/api/settings")
@RequiredArgsConstructor
public class UiSettingController implements ApplicationRunner {

    private static final List<String> LANGS = List.of("zh-CN", "zh-HK", "zh-MO", "zh-TW", "en", "ja", "ko", "es", "fr", "de", "ru", "pt", "it", "ar", "tr", "vi", "th", "id", "hi", "pl");
    private final JdbcTemplate jdbc;

    @Override
    public void run(ApplicationArguments args) {
        jdbc.execute("CREATE TABLE IF NOT EXISTS sys_user_ui (user_id BIGINT PRIMARY KEY, lang VARCHAR(10) NULL, theme TEXT NULL, updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP)");
        jdbc.execute("CREATE TABLE IF NOT EXISTS sys_user_workbench (user_id BIGINT PRIMARY KEY, layout MEDIUMTEXT NULL, updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP)");
    }

    /** 工作台布局：每个账号自己的组件列表与快捷入口（JSON 字符串，由前端解释）。 */
    @GetMapping("/workbench")
    public Result<Map<String, Object>> workbench() {
        List<Map<String, Object>> r = jdbc.queryForList("SELECT layout FROM sys_user_workbench WHERE user_id=?", CurrentUser.get().getUserId());
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("layout", r.isEmpty() ? null : r.get(0).get("layout"));
        return Result.ok(o);
    }

    @PutMapping("/workbench")
    public Result<Void> saveWorkbench(@RequestBody Map<String, Object> b) {
        String layout = b.get("layout") == null ? null : String.valueOf(b.get("layout"));
        if (layout != null && layout.length() > 60000) throw new com.chenglian.scm.common.BizException("工作台配置过大");
        jdbc.update("INSERT INTO sys_user_workbench(user_id,layout) VALUES(?,?) ON DUPLICATE KEY UPDATE layout=VALUES(layout)", CurrentUser.get().getUserId(), layout);
        return Result.ok();
    }

    @GetMapping("/ui")
    public Result<Map<String, Object>> get() {
        List<Map<String, Object>> r = jdbc.queryForList("SELECT lang, theme FROM sys_user_ui WHERE user_id=?", CurrentUser.get().getUserId());
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("lang", r.isEmpty() ? null : r.get(0).get("lang"));
        o.put("theme", r.isEmpty() ? null : r.get(0).get("theme"));
        return Result.ok(o);
    }

    @PutMapping("/ui")
    public Result<Void> save(@RequestBody Map<String, Object> b) {
        String lang = b.get("lang") == null ? null : String.valueOf(b.get("lang"));
        if (lang != null && !LANGS.contains(lang)) lang = null;
        String theme = b.get("theme") == null ? null : String.valueOf(b.get("theme"));
        if (theme != null && theme.length() > 2000) theme = null;
        jdbc.update("INSERT INTO sys_user_ui(user_id,lang,theme) VALUES(?,?,?) ON DUPLICATE KEY UPDATE lang=VALUES(lang), theme=VALUES(theme)", CurrentUser.get().getUserId(), lang, theme);
        return Result.ok();
    }
}
