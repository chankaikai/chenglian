package com.chenglian.scm.console;

import com.chenglian.scm.chat.ChatService;
import com.chenglian.scm.cloud.CloudService;
import com.chenglian.scm.common.BizException;
import com.chenglian.scm.system.DemoInitializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.*;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * 命令提示框（登录页 Ctrl+Shift+F10）：管理员身份核验 + 13 条维护命令。
 * 核验通过后得到一个 30 分钟有效的临时令牌；所有破坏性命令都要求前端二次确认（Y/N）后带 confirm=true 再次提交。
 */
@Service
public class ConsoleService {

    public static final String DEFAULT_PASSWORD = "Chenglian@123";
    private static final int MAX_FAIL = 5, LOCK_MINUTES = 10, TOKEN_MINUTES = 30;

    private record Session(long adminId, String adminName, LocalDateTime expires) {}

    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final Map<String, int[]> fails = new ConcurrentHashMap<>();
    private final Map<String, LocalDateTime> locked = new ConcurrentHashMap<>();
    private final SecureRandom rnd = new SecureRandom();

    private final JdbcTemplate db;
    private final PasswordEncoder encoder;
    private final ServiceFlags flags;
    private final CloudService cloud;
    private final ChatService chat;
    private final DemoInitializer demo;
    private final ConsoleSeed seed;
    private final ConsoleExtras extras;
    private final Path uploadRoot;

    public ConsoleService(JdbcTemplate db, PasswordEncoder encoder, ServiceFlags flags, CloudService cloud, ChatService chat,
                          DemoInitializer demo, ConsoleSeed seed, ConsoleExtras extras, @Value("${scm.upload-dir:/data/uploads}") String uploadDir) {
        this.db = db; this.encoder = encoder; this.flags = flags; this.cloud = cloud; this.chat = chat; this.demo = demo; this.seed = seed; this.extras = extras;
        this.uploadRoot = Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    // ------------------------------------------------------------------ 身份核验
    public Map<String, Object> verify(String name, String idCard, String empNo, String phone, String ip) {
        LocalDateTime until = locked.get(ip);
        if (until != null && until.isAfter(LocalDateTime.now())) throw new BizException(403, "验证失败次数过多，请 " + LOCK_MINUTES + " 分钟后再试");
        List<Map<String, Object>> rows = db.queryForList(
                "SELECT u.id,u.username,u.real_name,u.id_card,u.emp_no,u.phone FROM sys_user u JOIN sys_user_role ur ON ur.user_id=u.id JOIN sys_role r ON r.id=ur.role_id "
                        + "WHERE r.code='ADMIN' AND u.status=1 AND u.deleted=0 AND (LOWER(u.username)=LOWER(?) OR u.real_name=?)", name == null ? "" : name.trim(), name == null ? "" : name.trim());
        Map<String, Object> hit = null;
        boolean incomplete = false;
        for (Map<String, Object> r : rows) {
            String ic = str(r.get("id_card")), en = str(r.get("emp_no")), ph = str(r.get("phone"));
            if (ic.isEmpty() || en.isEmpty() || ph.isEmpty()) { incomplete = true; continue; }
            if (ic.equalsIgnoreCase(idCard == null ? "" : idCard.trim()) && en.equals(empNo == null ? "" : empNo.trim()) && ph.equals(phone == null ? "" : phone.trim())) { hit = r; break; }
        }
        if (hit == null) {
            int[] f = fails.computeIfAbsent(ip, k -> new int[1]);
            if (++f[0] >= MAX_FAIL) { locked.put(ip, LocalDateTime.now().plusMinutes(LOCK_MINUTES)); f[0] = 0; throw new BizException(403, "验证失败次数过多，已锁定 " + LOCK_MINUTES + " 分钟"); }
            if (incomplete && rows.size() == 1) throw new BizException(403, "该管理员账号尚未登记完整的身份证号/工号/手机号，无法使用命令提示框");
            throw new BizException(403, "身份验证失败（还可尝试 " + (MAX_FAIL - f[0]) + " 次）");
        }
        fails.remove(ip);
        sessions.values().removeIf(s -> s.expires().isBefore(LocalDateTime.now()));
        String token = UUID.randomUUID().toString().replace("-", "");
        long id = ((Number) hit.get("id")).longValue();
        sessions.put(token, new Session(id, String.valueOf(hit.get("username")), LocalDateTime.now().plusMinutes(TOKEN_MINUTES)));
        return Map.of("token", token, "admin", String.valueOf(hit.get("real_name")), "expiresMinutes", TOKEN_MINUTES);
    }

    private static String str(Object o) { return o == null ? "" : String.valueOf(o).trim(); }

    // ------------------------------------------------------------------ 命令执行
    /** 返回 {lines:[...], confirm:"确认提示"(需要确认时), ok:true/false} */
    public Map<String, Object> exec(String token, String line, boolean confirmed) {
        Session s = token == null ? null : sessions.get(token);
        if (s == null || s.expires().isBefore(LocalDateTime.now())) throw new BizException(401, "命令提示框会话已过期，请重新验证身份");
        String cmd = line == null ? "" : line.trim().replace('/', '\\');
        if (cmd.isEmpty()) return out(List.of());
        String[] parts = cmd.split("\\s+", 2);
        String name = parts[0].toLowerCase(Locale.ROOT), arg = parts.length > 1 ? parts[1].trim() : "";
        switch (name) {
            case "help": return out(help());
            case "reset-adminpassword": return needConfirm(confirmed, "真的要重置系统管理员密码吗？", () -> resetAdmin(s));
            case "stop-service-all": return toggle(confirmed, s, ServiceFlags.SERVICE_ALL, false, "stop-service-all", "除管理员外的所有用户将无法登录，已登录的用户会被立即踢出系统", "全站登录服务", "已关闭（仅管理员可登录）");
            case "start-service-all": return toggle(confirmed, s, ServiceFlags.SERVICE_ALL, true, "start-service-all", "所有用户将恢复正常登录", "全站登录服务", "已开启");
            case "stop-cloudservice": return toggle(confirmed, s, ServiceFlags.CLOUD, false, "stop-cloudservice", "将停止整个系统的云上云服务", "云服务", "已停止");
            case "start-cloudservice": return toggle(confirmed, s, ServiceFlags.CLOUD, true, "start-cloudservice", "将开启整个系统的云上云服务", "云服务", "已开启");
            case "stop-chatservice": return toggle(confirmed, s, ServiceFlags.CHAT, false, "stop-chatservice", "将停止群组空间聊天服务", "群组空间聊天服务", "已停止");
            case "start-chatservice": return toggle(confirmed, s, ServiceFlags.CHAT, true, "start-chatservice", "将开启群组空间聊天服务", "群组空间聊天服务", "已开启");
            case "reset-userpassword-all": return needConfirm(confirmed, "真的要重置所有用户的密码吗（管理员与演示账号除外）？", () -> resetAll(s));
            case "reset-cloudservice-all": return needConfirm(confirmed, "真的要清空所有用户云上云里的文件吗？此操作不可恢复！", () -> resetCloud(s));
            case "stop-service": return needConfirm(confirmed, "真的要关闭后端服务吗？关闭后需要在 Docker 中重新启动。", () -> stopService(s));
            case "oobe\\sysnodata": return needConfirm(confirmed, "真的要把系统恢复到最初始状态吗？除你以外的所有用户和全部业务数据、文件都会被清除，且不可恢复！", () -> oobeNoData(s));
            case "oobe\\sysdata": return oobeData(confirmed, s);
            case "status": return out(extras.status());
            case "online": return out(extras.online());
            case "whoami": return out(extras.whoami(s.adminName(), s.expires()));
            case "livekit": return out(extras.livekit());
            case "db": return out(extras.dbCheck());
            case "logs": return out(extras.logs(arg));
            case "unlock": return out(extras.unlock(arg, s.adminName()));
            case "kick": return out(extras.kick(arg, s.adminName()));
            case "disable": return out(extras.setStatus(arg, false, s.adminName()));
            case "enable": return out(extras.setStatus(arg, true, s.adminName()));
            case "reset2fa": return out(extras.reset2fa(arg, s.adminName()));
            case "demopwd": return out(extras.demoPassword(s.adminName()));
            case "clearcache": return out(extras.clearCache(s.adminName()));
            case "backup": return out(extras.backup());
            case "reset": return needConfirm(confirmed, "将清空全部业务数据与用户，并重新加载演示数据（相当于 oobe\\sysnodata 加 oobe\\sysdata），确认吗？", () -> {
                List<String> r = new ArrayList<>(oobeNoData(s));
                flags.remove(ServiceFlags.DEMO_OFF);
                int accounts = demo.seed();
                String summary = seed.seed();
                flags.set(ServiceFlags.OOBE_STATE, "DEMO");
                try { chat.syncAll(); } catch (RuntimeException ignored) { /* 群组稍后自动同步 */ }
                log(s, "reset", "恢复演示数据：" + accounts + " 个演示账号；" + summary);
                return List.of("已恢复到演示数据状态。", "演示账号 " + accounts + " 个，统一密码 " + DemoInitializer.PASSWORD + "；" + summary + "。");
            });
            case "reset-userpassword": {
                if (arg.isEmpty()) return out(List.of("用法：reset-userpassword <工号>", "例如：reset-userpassword E0012"));
                return needConfirm(confirmed, "真的要重置工号为 " + arg + " 的用户密码吗？", () -> resetOne(s, arg));
            }
            default: return out(List.of("未知命令：" + parts[0], "输入 help 查看可用命令。"));
        }
    }

    private static Map<String, Object> out(List<String> lines) { return new LinkedHashMap<>(Map.of("lines", lines)); }

    private Map<String, Object> needConfirm(boolean confirmed, String prompt, java.util.function.Supplier<List<String>> action) {
        if (!confirmed) { Map<String, Object> m = out(List.of()); m.put("confirm", prompt + "（Y/N）"); return m; }
        return out(action.get());
    }

    private List<String> help() {
        return List.of("常用命令（输入 help 随时查看）：",
                "  status                     一屏看全站开关、在线人数、内存、磁盘、数据库",
                "  online                     谁在线（IP 与归属地）",
                "  reset                      一键恢复到演示数据（答辩演示做乱了用）",
                "  demopwd                    演示账号密码重置回 " + DemoInitializer.PASSWORD + " 并解锁",
                "  unlock <工号>              解除账号登录锁定",
                "  kick <工号>                强制下线",
                "  disable / enable <工号>    停用 / 启用账号",
                "  reset2fa <工号>            清除两步验证绑定（换手机时用）",
                "  livekit                    检查会议服务能否连通",
                "  db                         检查数据库与各表数据量",
                "  logs [条数]                最近的失败操作",
                "  clearcache                 清空登录态缓存（改角色不生效时用）",
                "  backup                     数据库备份方法",
                "  whoami                     当前管理员与会话剩余时间",
                "",
                "维护命令：",
                "  reset-adminpassword        重置管理员密码",
                "  stop-service-all           除管理员外所有用户无法登录并被踢出",
                "  start-service-all          恢复用户登录",
                "  stop-cloudservice          停止整个系统云服务",
                "  start-cloudservice         开启整个系统云服务",
                "  stop-chatservice           停止群组空间聊天服务",
                "  start-chatservice          开启群组空间聊天服务",
                "  reset-userpassword-all     重置所有用户密码（管理员除外）",
                "  reset-cloudservice-all     清空所有用户云空间文件（不可恢复）",
                "  stop-service               关闭后端服务",
                "  oobe\\sysnodata             恢复到最初始状态（仅保留管理员，无任何数据）",
                "  oobe\\sysdata               在初始状态下加载演示数据（账号、基础资料、采购/组装/销售/财务示例单据）",
                "  reset-userpassword <工号>  重置指定用户密码",
                "  clear / exit               清屏 / 退出");
    }

    private Map<String, Object> toggle(boolean confirmed, Session s, String key, boolean target, String cmd, String effect, String label, String stateText) {
        boolean now = flags.on(key);
        if (now == target) {
            return out(List.of("命令 " + cmd + " 之前已经执行过了。", "当前状态：" + label + stateText + "。"));
        }
        return needConfirm(confirmed, effect + "，确认执行 " + cmd + " 吗？", () -> {
            flags.set(key, target ? "1" : "0");
            log(s, cmd, label + (target ? "开启" : "关闭"));
            return List.of("已执行 " + cmd + "。", "当前状态：" + label + stateText + "。");
        });
    }

    private String randomPassword() {
        String up = "ABCDEFGHJKLMNPQRSTUVWXYZ", low = "abcdefghijkmnopqrstuvwxyz", dig = "0123456789", sym = "!@#$%^&*-_=+?";
        List<Character> cs = new ArrayList<>();
        for (int i = 0; i < 4; i++) { cs.add(up.charAt(rnd.nextInt(up.length()))); cs.add(low.charAt(rnd.nextInt(low.length()))); cs.add(dig.charAt(rnd.nextInt(dig.length()))); }
        for (int i = 0; i < 3; i++) cs.add(sym.charAt(rnd.nextInt(sym.length())));
        Collections.shuffle(cs, rnd);
        StringBuilder sb = new StringBuilder();
        cs.forEach(sb::append);
        return sb.toString();
    }

    private void resetPwdSql(String where, Object... args) {
        List<Object> a = new ArrayList<>(List.of(encoder.encode(DEFAULT_PASSWORD)));
        a.addAll(Arrays.asList(args));
        db.update("UPDATE sys_user SET password=?, must_change_pwd=1, session_ver=session_ver+1, login_fail_count=0, lock_level=0, locked_until=NULL, perm_locked=0 WHERE " + where, a.toArray());
    }

    private List<String> resetAdmin(Session s) {
        String pwd = randomPassword();
        db.update("UPDATE sys_user SET password=?, must_change_pwd=1, session_ver=session_ver+1, login_fail_count=0, lock_level=0, locked_until=NULL, perm_locked=0 WHERE id=?", encoder.encode(pwd), s.adminId());
        log(s, "reset-adminpassword", "重置管理员 " + s.adminName() + " 的密码");
        return List.of("管理员 " + s.adminName() + " 的密码已重置。", "新的随机密码：", pwd, "请立即复制并妥善保管；登录后系统会要求你修改密码。");
    }

    private List<String> resetAll(Session s) {
        String where = "deleted=0 AND demo_flag=0 AND id NOT IN (SELECT ur.user_id FROM sys_user_role ur JOIN sys_role r ON r.id=ur.role_id WHERE r.code='ADMIN')";
        Integer n = db.queryForObject("SELECT COUNT(*) FROM sys_user WHERE " + where, Integer.class);
        resetPwdSql(where);
        log(s, "reset-userpassword-all", "重置 " + n + " 个用户的密码");
        return List.of("已重置 " + n + " 个用户的密码（管理员与演示账号不受影响）。", "默认密码：" + DEFAULT_PASSWORD, "这些用户下次登录必须先修改密码，已登录的会话已被下线。");
    }

    private List<String> resetOne(Session s, String empNo) {
        List<Map<String, Object>> r = db.queryForList("SELECT id,username,real_name FROM sys_user WHERE emp_no=? AND deleted=0", empNo);
        if (r.isEmpty()) return List.of("未找到工号为 " + empNo + " 的用户。");
        long id = ((Number) r.get(0).get("id")).longValue();
        Integer admin = db.queryForObject("SELECT COUNT(*) FROM sys_user_role ur JOIN sys_role ro ON ro.id=ur.role_id WHERE ur.user_id=? AND ro.code='ADMIN'", Integer.class, id);
        if (admin != null && admin > 0) return List.of("该账号是管理员，请使用 reset-adminpassword 重置管理员密码。");
        resetPwdSql("id=?", id);
        log(s, "reset-userpassword", "重置工号 " + empNo + "（" + r.get(0).get("real_name") + "）的密码");
        return List.of("已重置 " + r.get(0).get("real_name") + "（工号 " + empNo + "）的密码。", "默认密码：" + DEFAULT_PASSWORD, "该用户下次登录必须先修改密码。");
    }

    private List<String> resetCloud(Session s) {
        int n = cloud.releaseAll();
        log(s, "reset-cloudservice-all", "清空所有云上云文件，共 " + n + " 个");
        return List.of("所有用户的云上云文件已清空，共删除 " + n + " 个文件，已释放全部空间，且无法恢复。");
    }

    private List<String> stopService(Session s) {
        log(s, "stop-service", "关闭后端服务");
        Thread t = new Thread(() -> {
            try { Thread.sleep(1500); } catch (InterruptedException ignored) { /* 直接退出 */ }
            System.exit(0);
        }, "console-stop");
        t.setDaemon(true);
        t.start();
        return List.of("后端服务将在 2 秒后关闭。", "前端与数据库容器不会被后端关闭，如需一并停止请在 Docker Desktop 中停止，或执行 docker compose -p scm down。", "再次启动：docker compose -p scm up。");
    }

    private List<String> oobeNoData(Session s) {
        Set<String> keep = Set.of("sys_role", "sys_dept", "sys_user", "sys_user_role", "sys_flag", "sc_flow_rule");
        List<String> tables = db.queryForList("SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_TYPE='BASE TABLE'", String.class);
        int cleared = 0;
        for (String t : tables) {
            if (keep.contains(t.toLowerCase(Locale.ROOT))) continue;
            db.execute("TRUNCATE TABLE `" + t + "`");
            cleared++;
        }
        db.update("DELETE FROM sys_user_role WHERE user_id<>?", s.adminId());
        int users = db.update("DELETE FROM sys_user WHERE id<>?", s.adminId());
        int files = wipeUploads();
        flags.set(ServiceFlags.DEMO_OFF, "1");
        flags.set(ServiceFlags.OOBE_STATE, "EMPTY");
        try { chat.syncAll(); } catch (RuntimeException ignored) { /* 群组稍后自动同步 */ }
        log(s, "oobe\\sysnodata", "系统恢复到初始状态：清空 " + cleared + " 张数据表、删除 " + users + " 个用户、" + files + " 个文件");
        return List.of("系统已恢复到最初始状态。", "已清空 " + cleared + " 张业务数据表，删除 " + users + " 个用户账号和 " + files + " 个上传文件。",
                "目前系统里只有管理员 " + s.adminName() + " 一人，且没有任何业务数据（角色与部门结构保留）。",
                "如需体验，可执行 oobe\\sysdata 加载演示数据。");
    }

    private int wipeUploads() {
        if (!Files.isDirectory(uploadRoot)) return 0;
        int[] n = {0};
        try (Stream<Path> w = Files.walk(uploadRoot)) {
            w.sorted(Comparator.reverseOrder()).filter(p -> !p.equals(uploadRoot)).forEach(p -> {
                try { if (Files.isRegularFile(p)) n[0]++; Files.deleteIfExists(p); } catch (IOException ignored) { /* 个别文件删不掉不影响整体 */ }
            });
        } catch (IOException ignored) { /* 目录读取失败时跳过 */ }
        return n[0];
    }

    private Map<String, Object> oobeData(boolean confirmed, Session s) {
        if (!"EMPTY".equals(flags.get(ServiceFlags.OOBE_STATE, ""))) {
            return out(List.of("无法执行：系统当前不是初始状态。", "请先执行 oobe\\sysnodata 将系统恢复到最初始状态，再执行本命令。"));
        }
        return needConfirm(confirmed, "将向系统写入一套演示数据（演示账号 + 基础资料 + 采购、财务、组装、销售的示例单据），确认吗？", () -> {
            flags.remove(ServiceFlags.DEMO_OFF);
            int accounts = demo.seed();
            String summary = seed.seed();
            flags.set(ServiceFlags.OOBE_STATE, "DEMO");
            try { chat.syncAll(); } catch (RuntimeException ignored) { /* 群组稍后自动同步 */ }
            log(s, "oobe\\sysdata", "加载演示数据：" + accounts + " 个演示账号；" + summary);
            return List.of("演示数据已加载。", "演示账号：" + accounts + " 个（每个角色一个，统一密码 " + DemoInitializer.PASSWORD + "，登录页可一键填入）。", summary + "。");
        });
    }

    // ------------------------------------------------------------------ 审计
    private void log(Session s, String cmd, String detail) {
        try {
            db.update("INSERT INTO sys_op_log(username,http_method,uri,action,request_body,success,created_at) VALUES(?,?,?,?,?,1,NOW())",
                    s.adminName(), "CMD", "/console/" + cmd, "命令提示框：" + cmd, detail);
        } catch (RuntimeException ignored) { /* 日志失败不影响命令 */ }
    }
}
