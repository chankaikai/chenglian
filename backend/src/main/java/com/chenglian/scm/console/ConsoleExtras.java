package com.chenglian.scm.console;

import com.chenglian.scm.security.OnlineTracker;
import com.chenglian.scm.security.SessionGuard;
import com.chenglian.scm.system.DemoInitializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;

/**
 * 命令提示框的「状态 / 排查 / 用户处理」类命令。名字尽量短、好记：
 * status、online、whoami、livekit、db、logs、unlock、kick、disable、enable、reset2fa、demopwd、clearcache、backup。
 * 这些命令都不破坏数据，所以不需要二次确认（会改动账号状态的会写入操作日志）。
 */
@Component
public class ConsoleExtras {

    private final JdbcTemplate db;
    private final ServiceFlags flags;
    private final OnlineTracker online;
    private final SessionGuard guard;
    private final org.springframework.security.crypto.password.PasswordEncoder encoder;
    @Value("${scm.livekit.internal-url:http://livekit:7880}")
    private String livekitUrl;

    public ConsoleExtras(JdbcTemplate db, ServiceFlags flags, OnlineTracker online, SessionGuard guard,
                         org.springframework.security.crypto.password.PasswordEncoder encoder) {
        this.db = db; this.flags = flags; this.online = online; this.guard = guard; this.encoder = encoder;
    }

    private static String onoff(boolean b) { return b ? "开启" : "关闭"; }

    public List<String> status() {
        List<String> r = new ArrayList<>();
        r.add("—— 服务开关 ——");
        r.add("全站登录：" + onoff(flags.on(ServiceFlags.SERVICE_ALL)) + "    云上云：" + onoff(flags.on(ServiceFlags.CLOUD)) + "    群组聊天：" + onoff(flags.on(ServiceFlags.CHAT)));
        r.add("系统状态：" + switch (flags.get(ServiceFlags.OOBE_STATE, "")) { case "EMPTY" -> "初始（无数据）"; case "DEMO" -> "演示数据"; default -> "正常使用"; });
        r.add("—— 运行情况 ——");
        r.add("当前在线：" + online.online().size() + " 人（2 分钟内有操作）");
        Runtime rt = Runtime.getRuntime();
        long used = (rt.totalMemory() - rt.freeMemory()) >> 20, max = rt.maxMemory() >> 20;
        r.add("后端内存：已用 " + used + " MB / 上限 " + max + " MB");
        long up = ManagementFactory.getRuntimeMXBean().getUptime() / 1000;
        r.add("已运行：" + up / 3600 + " 小时 " + up % 3600 / 60 + " 分钟");
        File root = new File("/");
        r.add("磁盘剩余：" + (root.getUsableSpace() >> 30) + " GB / 共 " + (root.getTotalSpace() >> 30) + " GB");
        try {
            long t = System.currentTimeMillis();
            Integer users = db.queryForObject("SELECT COUNT(*) FROM sys_user WHERE deleted=0", Integer.class);
            Integer failToday = db.queryForObject("SELECT COUNT(*) FROM sys_op_log WHERE success=0 AND created_at>=CURDATE()", Integer.class);
            r.add("数据库：正常（响应 " + (System.currentTimeMillis() - t) + " ms），用户 " + users + " 个，今日失败操作 " + failToday + " 次");
        } catch (RuntimeException e) {
            r.add("数据库：异常（" + e.getMessage() + "）");
        }
        return r;
    }

    public List<String> online() {
        List<Map<String, Object>> list = online.online();
        if (list.isEmpty()) return List.of("当前没有在线用户。");
        List<String> r = new ArrayList<>();
        r.add("在线 " + list.size() + " 人：");
        for (Map<String, Object> m : list) {
            r.add("  " + m.get("realName") + "（" + m.get("username") + "）  " + m.get("ip") + "  " + m.get("region") + "  空闲 " + m.get("idleSeconds") + " 秒");
        }
        return r;
    }

    public List<String> whoami(String adminName, java.time.LocalDateTime expires) {
        long left = Math.max(0, java.time.Duration.between(java.time.LocalDateTime.now(), expires).toMinutes());
        return List.of("当前管理员：" + adminName, "本次会话还剩 " + left + " 分钟（超时后需重新验证身份）。");
    }

    public List<String> livekit() {
        try {
            HttpClient c = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
            HttpResponse<String> resp = c.send(HttpRequest.newBuilder(URI.create(livekitUrl)).timeout(Duration.ofSeconds(3)).GET().build(), HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() < 500) {
                return List.of("会议服务（livekit）可以连通，状态码 " + resp.statusCode() + "。",
                        "如果浏览器里仍然进不了会议，问题在媒体端口：请检查 .env 的 HOST_IP 是否为服务器公网 IP，", "以及云防火墙是否放行 TCP 7881、UDP 50000-50100。");
            }
            return List.of("会议服务返回异常状态码 " + resp.statusCode() + "，请在服务器上执行 docker logs chenglian-livekit --tail 50 查看。");
        } catch (Exception e) {
            return List.of("连不上会议服务（" + livekitUrl + "）：" + e.getClass().getSimpleName(), "请在服务器上执行 docker ps 确认 chenglian-livekit 在运行，再看 docker logs chenglian-livekit --tail 50。");
        }
    }

    public List<String> dbCheck() {
        List<String> r = new ArrayList<>();
        String[][] t = {{"sys_user", "用户"}, {"sys_role", "角色"}, {"bd_spu", "商品"}, {"sc_demand", "采购需求"}, {"sc_order", "采购订单"}, {"sc_shipment", "发货单"}, {"sc_statement", "对账单"}};
        for (String[] x : t) {
            try { r.add(String.format("  %-12s %s 条", x[1], db.queryForObject("SELECT COUNT(*) FROM " + x[0], Integer.class))); }
            catch (RuntimeException e) { r.add("  " + x[1] + "（" + x[0] + "）：读取失败"); }
        }
        Integer tables = db.queryForObject("SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE()", Integer.class);
        r.add(0, "数据库连接正常，共 " + tables + " 张表：");
        return r;
    }

    public List<String> logs(String arg) {
        int n = 10;
        try { if (!arg.isEmpty()) n = Math.max(1, Math.min(50, Integer.parseInt(arg.trim()))); } catch (NumberFormatException ignored) { /* 用默认值 */ }
        List<Map<String, Object>> rows = db.queryForList("SELECT username,action,uri,created_at FROM sys_op_log WHERE success=0 ORDER BY id DESC LIMIT ?", n);
        if (rows.isEmpty()) return List.of("没有失败的操作记录。");
        List<String> r = new ArrayList<>();
        r.add("最近 " + rows.size() + " 条失败操作：");
        for (Map<String, Object> m : rows) r.add("  " + m.get("created_at") + "  " + m.get("username") + "  " + (m.get("action") == null ? m.get("uri") : m.get("action")));
        return r;
    }

    // ------------------------------------------------------------------ 用户处理（参数：工号或个人ID）
    private Map<String, Object> find(String key) {
        List<Map<String, Object>> r = db.queryForList("SELECT id,username,real_name,status FROM sys_user WHERE deleted=0 AND (emp_no=? OR LOWER(username)=LOWER(?)) LIMIT 1", key, key);
        return r.isEmpty() ? null : r.get(0);
    }

    private boolean isAdmin(long id) {
        Integer n = db.queryForObject("SELECT COUNT(*) FROM sys_user_role ur JOIN sys_role r ON r.id=ur.role_id WHERE ur.user_id=? AND r.code='ADMIN'", Integer.class, id);
        return n != null && n > 0;
    }

    private static String need(String usage) { return "用法：" + usage + "（参数填工号或个人ID）"; }

    public List<String> unlock(String key, String by) {
        if (key.isEmpty()) return List.of(need("unlock <工号>"));
        Map<String, Object> u = find(key);
        if (u == null) return List.of("未找到用户：" + key);
        db.update("UPDATE sys_user SET login_fail_count=0, lock_level=0, locked_until=NULL, perm_locked=0 WHERE id=?", u.get("id"));
        guard.invalidate(((Number) u.get("id")).longValue());
        audit(by, "unlock", "解除 " + u.get("username") + " 的登录锁定");
        return List.of("已解除 " + u.get("real_name") + "（" + u.get("username") + "）的登录锁定，可以重新登录。");
    }

    public List<String> kick(String key, String by) {
        if (key.isEmpty()) return List.of(need("kick <工号>"));
        Map<String, Object> u = find(key);
        if (u == null) return List.of("未找到用户：" + key);
        long id = ((Number) u.get("id")).longValue();
        db.update("UPDATE sys_user SET session_ver=session_ver+1 WHERE id=?", id);
        online.remove(id); guard.invalidate(id);
        audit(by, "kick", "强制 " + u.get("username") + " 下线");
        return List.of("已强制 " + u.get("real_name") + "（" + u.get("username") + "）下线，TA 需要重新登录。");
    }

    public List<String> setStatus(String key, boolean enable, String by) {
        String cmd = enable ? "enable" : "disable";
        if (key.isEmpty()) return List.of(need(cmd + " <工号>"));
        Map<String, Object> u = find(key);
        if (u == null) return List.of("未找到用户：" + key);
        long id = ((Number) u.get("id")).longValue();
        if (isAdmin(id)) return List.of("不能对管理员账号执行 " + cmd + "。");
        db.update("UPDATE sys_user SET status=?, session_ver=session_ver+1 WHERE id=?", enable ? 1 : 0, id);
        online.remove(id); guard.invalidate(id);
        audit(by, cmd, (enable ? "启用 " : "停用 ") + u.get("username"));
        return List.of("已" + (enable ? "启用" : "停用") + " " + u.get("real_name") + "（" + u.get("username") + "）" + (enable ? "。" : "，并已强制下线。"));
    }

    public List<String> reset2fa(String key, String by) {
        if (key.isEmpty()) return List.of(need("reset2fa <工号>"));
        Map<String, Object> u = find(key);
        if (u == null) return List.of("未找到用户：" + key);
        db.update("UPDATE sys_user SET twofa_enabled=0, twofa_secret=NULL WHERE id=?", u.get("id"));
        audit(by, "reset2fa", "清除 " + u.get("username") + " 的两步验证绑定");
        return List.of("已清除 " + u.get("real_name") + "（" + u.get("username") + "）的 2FA 绑定，下次登录时会重新引导绑定。");
    }

    public List<String> demoPassword(String by) {
        int n = db.update("UPDATE sys_user SET password=?, must_change_pwd=0, session_ver=session_ver+1, login_fail_count=0, lock_level=0, locked_until=NULL, perm_locked=0 WHERE demo_flag=1", encoder.encode(DemoInitializer.PASSWORD));
        audit(by, "demopwd", "重置 " + n + " 个演示账号的密码");
        return List.of("已把 " + n + " 个演示账号的密码重置为 " + DemoInitializer.PASSWORD + "，并解除锁定。");
    }

    public List<String> clearCache(String by) {
        guard.clear();
        audit(by, "clearcache", "清空登录态缓存");
        return List.of("已清空登录态缓存。改过角色或状态后不生效时，执行它即可立刻生效。");
    }

    public List<String> backup() {
        return List.of("数据库备份需要在服务器上执行（后端容器里没有备份工具）：",
                "  cd 项目目录 && ./scripts/backup.sh",
                "备份文件在 backups/ 目录，恢复用 ./scripts/restore.sh <文件名>。");
    }

    private void audit(String by, String cmd, String detail) {
        try {
            db.update("INSERT INTO sys_op_log(username,http_method,uri,action,request_body,success,created_at) VALUES(?,?,?,?,?,1,NOW())", by, "CMD", "/console/" + cmd, "命令提示框：" + cmd, detail);
        } catch (RuntimeException ignored) { /* 日志失败不影响命令 */ }
    }
}
