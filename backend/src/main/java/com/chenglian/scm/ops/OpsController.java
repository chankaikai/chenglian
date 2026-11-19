package com.chenglian.scm.ops;

import com.chenglian.scm.common.BizException;
import com.chenglian.scm.common.Result;
import com.chenglian.scm.security.ClientIp;
import com.chenglian.scm.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** 运维与安全：服务器/接口监控、数据备份恢复、IP 白名单、系统配置（仅系统管理员） */
@RestController
@RequestMapping("/api/system/ops")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class OpsController {

    private final JdbcTemplate jdbc;
    private final OpsConfig config;
    private final IpRules ipRules;
    private final ApiMetrics metrics;
    private final BackupService backups;

    private static final Set<String> KEYS = Set.of("ip_whitelist_enabled", "backup_auto", "backup_keep", "slow_ms");

    // ---------------- 监控 ----------------

    @GetMapping("/monitor/server")
    public Result<Map<String, Object>> server() {
        Map<String, Object> m = new LinkedHashMap<>();
        Runtime rt = Runtime.getRuntime();
        m.put("uptimeSeconds", ManagementFactory.getRuntimeMXBean().getUptime() / 1000);
        m.put("jvmUsedMb", (rt.totalMemory() - rt.freeMemory()) / 1048576);
        m.put("jvmMaxMb", rt.maxMemory() / 1048576);
        m.put("threads", ManagementFactory.getThreadMXBean().getThreadCount());
        m.put("processors", rt.availableProcessors());
        if (ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
            m.put("cpuPercent", pct(os.getCpuLoad()));
            m.put("processCpuPercent", pct(os.getProcessCpuLoad()));
            m.put("memTotalMb", os.getTotalMemorySize() / 1048576);
            m.put("memFreeMb", os.getFreeMemorySize() / 1048576);
        }
        try {
            Path d = backups.dir();
            m.put("diskTotalGb", d.toFile().getTotalSpace() / 1073741824L);
            m.put("diskFreeGb", d.toFile().getUsableSpace() / 1073741824L);
        } catch (Exception ignored) {
            // 磁盘信息取不到就不显示
        }
        long t = System.nanoTime();
        try {
            jdbc.queryForObject("SELECT 1", Integer.class);
            m.put("dbOk", true);
        } catch (Exception e) {
            m.put("dbOk", false);
        }
        m.put("dbPingMs", (System.nanoTime() - t) / 1_000_000);
        try {
            for (Map<String, Object> r : jdbc.queryForList("SHOW GLOBAL STATUS WHERE Variable_name IN ('Threads_connected','Slow_queries','Uptime')")) {
                String k = String.valueOf(r.get("Variable_name"));
                m.put("db" + k.replace("_", ""), r.get("Value"));
            }
        } catch (Exception ignored) {
            // 没有权限时不显示数据库状态
        }
        return Result.ok(m);
    }

    private static double pct(double v) {
        return v < 0 ? -1 : Math.round(v * 1000) / 10.0;
    }

    @GetMapping("/monitor/api")
    public Result<Map<String, Object>> api() {
        return Result.ok(metrics.snapshot());
    }

    // ---------------- 备份 ----------------

    @GetMapping("/backups")
    public Result<List<Map<String, Object>>> listBackups() {
        return Result.ok(com.chenglian.scm.sc.TableCrud.camelRows(jdbc.queryForList("SELECT * FROM sys_backup ORDER BY id DESC LIMIT 200")));
    }

    @PostMapping("/backups")
    public Result<Map<String, Object>> backupNow() throws Exception {
        return Result.ok(backups.backup("MANUAL", CurrentUser.get().getUsername()));
    }

    @GetMapping("/backups/{id}/download")
    public ResponseEntity<Resource> download(@PathVariable long id) throws Exception {
        String name = jdbc.queryForObject("SELECT file_name FROM sys_backup WHERE id=?", String.class, id);
        Path p = backups.file(name);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"").contentLength(Files.size(p)).body(new FileSystemResource(p));
    }

    /** MySQL 慢查询明细（需数据库开启慢日志并输出到表，compose 已默认开启）：最近 100 条，SQL 文本截断到 600 字。 */
    @GetMapping("/monitor/slow-sql")
    public Result<List<Map<String, Object>>> slowSql() {
        try {
            return Result.ok(jdbc.queryForList("SELECT start_time AS at, user_host AS host, TIME_TO_SEC(query_time) + MICROSECOND(query_time) / 1000000 AS seconds, "
                    + "rows_examined AS rowsExamined, rows_sent AS rowsSent, LEFT(CONVERT(sql_text USING utf8mb4), 600) AS sqlText FROM mysql.slow_log ORDER BY start_time DESC LIMIT 100"));
        } catch (Exception e) {
            throw new BizException("读取不到慢查询日志：请确认 MySQL 已开启 slow_query_log 且 log_output=TABLE（" + e.getMessage() + "）");
        }
    }

    @DeleteMapping("/monitor/slow-sql")
    public Result<Void> clearSlowSql() {
        try {
            jdbc.execute("SET GLOBAL slow_query_log='OFF'");
            jdbc.execute("TRUNCATE TABLE mysql.slow_log");
        } catch (Exception e) {
            throw new BizException("清空失败：" + e.getMessage());
        } finally {
            try { jdbc.execute("SET GLOBAL slow_query_log='ON'"); } catch (Exception ignored) { /* 没有权限就保持原状 */ }
        }
        return Result.ok();
    }

    @DeleteMapping("/backups/{id}")
    public Result<Void> deleteBackup(@PathVariable long id) throws Exception {
        List<String> r = jdbc.queryForList("SELECT file_name FROM sys_backup WHERE id=?", String.class, id);
        if (r.isEmpty()) throw new BizException("备份不存在");
        backups.deleteBackupFiles(r.get(0));
        jdbc.update("DELETE FROM sys_backup WHERE id=?", id);
        return Result.ok();
    }

    /** 恢复会覆盖当前全部业务数据：必须在请求里带上 confirm=RESTORE。恢复前会自动再做一份备份。 */
    @PostMapping("/backups/{id}/restore")
    public Result<Map<String, Object>> restore(@PathVariable long id, @RequestBody Map<String, Object> body) throws Exception {
        if (!"RESTORE".equals(body.get("confirm"))) throw new BizException("请输入 RESTORE 确认恢复");
        List<String> r = jdbc.queryForList("SELECT file_name FROM sys_backup WHERE id=?", String.class, id);
        if (r.isEmpty()) throw new BizException("备份不存在");
        return Result.ok(backups.restore(r.get(0), CurrentUser.get().getUsername()));
    }

    // ---------------- IP 白名单 ----------------

    @GetMapping("/whitelist")
    public Result<List<Map<String, Object>>> whitelist() {
        return Result.ok(com.chenglian.scm.sc.TableCrud.camelRows(jdbc.queryForList("SELECT * FROM sys_ip_whitelist ORDER BY id")));
    }

    @PostMapping("/whitelist")
    public Result<Void> addRule(@RequestBody Map<String, Object> b) {
        String cidr = b.get("cidr") == null ? "" : String.valueOf(b.get("cidr")).trim();
        if (!IpRules.valid(cidr)) throw new BizException("请填写正确的 IP 或 IPv4 网段（如 10.0.0.5 或 10.0.0.0/24）");
        try {
            jdbc.update("INSERT INTO sys_ip_whitelist (cidr,remark,enabled,created_by,created_at) VALUES (?,?,1,?,NOW())", cidr, b.get("remark") == null ? null : String.valueOf(b.get("remark")).trim(), CurrentUser.get().getUsername());
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw new BizException("该规则已存在");
        }
        ipRules.refresh();
        return Result.ok();
    }

    @DeleteMapping("/whitelist/{id}")
    public Result<Void> delRule(@PathVariable long id, HttpServletRequest req) {
        if (config.on("ip_whitelist_enabled", false)) {
            List<String> rest = jdbc.queryForList("SELECT cidr FROM sys_ip_whitelist WHERE enabled=1 AND id<>?", String.class, id);
            if (!rest.isEmpty() && !IpRules.matchAny(rest, ClientIp.of(req)) && !isLoop(ClientIp.of(req))) throw new BizException("删除后你当前的 IP 将不在白名单内，会被锁在系统外，请先添加你的 IP");
        }
        jdbc.update("DELETE FROM sys_ip_whitelist WHERE id=?", id);
        ipRules.refresh();
        return Result.ok();
    }

    private static boolean isLoop(String ip) {
        return "127.0.0.1".equals(ip) || "::1".equals(ip);
    }

    // ---------------- 配置与安全状态 ----------------

    @GetMapping("/config")
    public Result<List<Map<String, Object>>> configs() {
        return Result.ok(jdbc.queryForList("SELECT k `key`, v `value`, remark, updated_by updatedBy, updated_at updatedAt FROM sys_config ORDER BY k"));
    }

    @PutMapping("/config")
    public Result<Void> setConfig(@RequestBody Map<String, Object> b, HttpServletRequest req) {
        for (Map.Entry<String, Object> e : b.entrySet()) {
            String k = e.getKey(), v = String.valueOf(e.getValue()).trim();
            if (!KEYS.contains(k)) throw new BizException("不支持的配置项：" + k);
            switch (k) {
                case "ip_whitelist_enabled", "backup_auto" -> {
                    if (!v.equals("0") && !v.equals("1")) throw new BizException("开关只能是 0 或 1");
                    if (k.equals("ip_whitelist_enabled") && v.equals("1")) {
                        List<String> rules = jdbc.queryForList("SELECT cidr FROM sys_ip_whitelist WHERE enabled=1", String.class);
                        String ip = ClientIp.of(req);
                        if (rules.isEmpty()) throw new BizException("白名单还是空的，请先添加规则（包含你当前的 IP：" + ip + "）");
                        if (!IpRules.matchAny(rules, ip) && !isLoop(ip)) throw new BizException("你当前的 IP " + ip + " 不在白名单内，启用会把你自己锁在系统外");
                    }
                }
                case "backup_keep" -> checkRange(v, 1, 60, "备份保留份数");
                case "slow_ms" -> checkRange(v, 100, 60000, "慢接口阈值");
                default -> throw new BizException("不支持的配置项");
            }
            config.set(k, v, CurrentUser.get().getUsername());
        }
        ipRules.refresh();
        return Result.ok();
    }

    private static void checkRange(String v, int lo, int hi, String name) {
        try {
            int n = Integer.parseInt(v);
            if (n < lo || n > hi) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            throw new BizException(name + "需要是 " + lo + "～" + hi + " 之间的整数");
        }
    }

    @org.springframework.beans.factory.annotation.Value("${scm.cors-origins:}")
    private String corsOrigins;

    /** 传输与跨域安全状态（只读）：HTTPS 由前置 nginx 负责，这里只报告当前请求是否走了 HTTPS */
    @GetMapping("/security")
    public Result<Map<String, Object>> security(HttpServletRequest req) {
        Map<String, Object> m = new LinkedHashMap<>();
        String proto = req.getHeader("X-Forwarded-Proto");
        m.put("https", req.isSecure() || "https".equalsIgnoreCase(proto));
        m.put("clientIp", ClientIp.of(req));
        m.put("corsOrigins", corsOrigins.isBlank() ? "仅同源（未开放跨域）" : corsOrigins);
        m.put("whitelistEnforced", ipRules.enforced());
        return Result.ok(m);
    }
}
