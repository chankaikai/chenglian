package com.chenglian.scm.system.controller;

import com.chenglian.scm.common.BizException;
import com.chenglian.scm.common.Result;
import com.chenglian.scm.security.CurrentUser;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 公司品牌：Logo 与公司名称。登录页要显示，所以读取接口不需要登录；修改仅管理员。 */
@RestController
@RequiredArgsConstructor
public class BrandController {

    private final JdbcTemplate jdbc;

    @PostConstruct
    void init() {
        jdbc.execute("CREATE TABLE IF NOT EXISTS sys_brand (k VARCHAR(20) PRIMARY KEY, v MEDIUMTEXT NULL)");
    }

    private String get(String k) {
        List<String> l = jdbc.queryForList("SELECT v FROM sys_brand WHERE k=?", String.class, k);
        return l.isEmpty() ? null : l.get(0);
    }

    @GetMapping("/api/auth/brand")
    public Result<Map<String, Object>> brand() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("logo", get("logo"));
        m.put("name", get("name"));
        return Result.ok(m);
    }

    @PutMapping("/api/settings/brand")
    public Result<Void> save(@RequestBody Map<String, String> b) {
        CurrentUser.require("ADMIN");
        String logo = b.get("logo"), name = b.get("name") == null ? "" : b.get("name").trim();
        if (name.length() > 30) throw new BizException("公司名称不能超过 30 个字");
        if (logo != null && !logo.isEmpty()) {
            if (!logo.matches("^data:image/(png|jpeg|webp|svg\\+xml);base64,[A-Za-z0-9+/=]+$")) throw new BizException("Logo 仅支持 PNG、JPG、WEBP、SVG 图片");
            if (logo.length() > 900_000) throw new BizException("Logo 图片不能超过 600KB");
        }
        jdbc.update("INSERT INTO sys_brand(k,v) VALUES('logo',?) ON DUPLICATE KEY UPDATE v=VALUES(v)", logo == null || logo.isEmpty() ? null : logo);
        jdbc.update("INSERT INTO sys_brand(k,v) VALUES('name',?) ON DUPLICATE KEY UPDATE v=VALUES(v)", name.isEmpty() ? null : name);
        return Result.ok();
    }
}
