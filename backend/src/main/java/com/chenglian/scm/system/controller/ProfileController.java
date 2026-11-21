package com.chenglian.scm.system.controller;

import com.chenglian.scm.common.Times;
import com.chenglian.scm.common.BizException;
import com.chenglian.scm.common.Result;
import com.chenglian.scm.security.CurrentUser;
import com.chenglian.scm.system.service.AccountRules;
import com.chenglian.scm.system.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import com.chenglian.scm.chat.ChatService;
import com.chenglian.scm.security.TotpUtil;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.*;

/** 个人资料：只读展示 + 个人ID 修改（每 30 天一次，须先检测唯一性）。 */
@RestController
@RequestMapping("/api/profile")
@RequiredArgsConstructor
public class ProfileController {

    private static final int CHANGE_DAYS = 30;
    private static final int FREEZE_DAYS = 90;

    private final JdbcTemplate jdbc;
    private final AccountRules rules;
    private final com.chenglian.scm.system.service.RecoveryCodes recovery;
    private final AuthService authService;
    private final ChatService chat;
    private final PasswordEncoder encoder;
    private final com.chenglian.scm.cache.KvStore kv;

    @GetMapping
    public Result<Map<String, Object>> me() {
        Long id = CurrentUser.get().getUserId();
        Map<String, Object> u = jdbc.queryForMap("SELECT u.username, u.real_name, u.gender, u.emp_no, u.id_card, u.phone, u.position, u.twofa_enabled, u.force_2fa, "
                + "u.username_changed_at, u.demo_flag, d.name AS dept_name FROM sys_user u LEFT JOIN sys_dept d ON d.id=u.dept_id WHERE u.id=?", id);
        List<String> roleNames = jdbc.queryForList("SELECT r.name FROM sys_user_role ur JOIN sys_role r ON r.id=ur.role_id WHERE ur.user_id=?", String.class, id);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("username", u.get("username"));
        r.put("realName", u.get("real_name"));
        r.put("gender", u.get("gender"));
        r.put("empNo", u.get("emp_no"));
        r.put("idCard", AccountRules.mask((String) u.get("id_card")));
        r.put("phone", maskPhone((String) u.get("phone")));
        r.put("position", u.get("position"));
        r.put("deptName", u.get("dept_name"));
        r.put("roleNames", roleNames);
        r.put("twofaEnabled", ((Number) u.get("twofa_enabled")).intValue() == 1);
        r.put("requires2fa", AccountRules.requires2fa(CurrentUser.get().getRoles()) || ((Number) u.get("force_2fa")).intValue() == 1);
        r.put("recoveryLeft", recovery.remaining(id));
        r.put("demo", ((Number) u.get("demo_flag")).intValue() == 1);
        LocalDateTime at = Times.ldt(u.get("username_changed_at"));
        r.put("usernameChangedAt", at);
        r.put("nextChangeAt", at == null ? null : at.plusDays(CHANGE_DAYS));
        r.put("canChangeUsername", at == null || at.plusDays(CHANGE_DAYS).isBefore(LocalDateTime.now()));
        return Result.ok(r);
    }

    // ------------------------------------------------------------ 个人信息扩展 / 打码 / 头像
    static String maskPhone(String p) { return p == null || p.length() < 7 ? p : p.substring(0, 3) + "****" + p.substring(p.length() - 4); }
    static String maskAddr(String a) { return a == null || a.length() < 4 ? a : a.substring(0, Math.min(3, a.length() / 2)) + "********"; }

    private Map<String, Object> ext(long id, boolean full) {
        List<Map<String, Object>> l = jdbc.queryForList("SELECT * FROM sys_user_profile WHERE user_id=?", id);
        Map<String, Object> p = l.isEmpty() ? new HashMap<>() : l.get(0);
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("countryCode", p.get("country_code")); o.put("countryName", p.get("country_name"));
        o.put("province", p.get("province")); o.put("city", p.get("city")); o.put("county", p.get("county"));
        o.put("nativePlace", p.get("native_place"));
        String addr = (String) p.get("address");
        o.put("address", full ? addr : maskAddr(addr));
        o.put("hasAvatar", p.get("avatar_file_id") != null);
        o.put("done", p.get("done") != null && ((Number) p.get("done")).intValue() == 1);
        return o;
    }

    @GetMapping("/ext")
    public Result<Map<String, Object>> getExt() { return Result.ok(ext(CurrentUser.get().getUserId(), false)); }

    private static String clean(Object o, int max) {
        if (o == null) return null;
        String v = String.valueOf(o).strip();
        if (v.isEmpty()) return null;
        if (v.length() > max) throw new BizException("内容过长（最多 " + max + " 个字符）");
        return v;
    }

    @PutMapping("/ext")
    public Result<Map<String, Object>> saveExt(@RequestBody Map<String, Object> b) {
        long id = CurrentUser.get().getUserId();
        Map<String, Object> old = ext(id, true);
        String addr = clean(b.get("address"), 200);
        if (addr != null && addr.contains("*")) addr = (String) old.get("address");      // 没点开眼睛修改过的打码值，保持原样
        String country = clean(b.get("countryName"), 80), code = clean(b.get("countryCode"), 8);
        String prov = clean(b.get("province"), 80), city = clean(b.get("city"), 80), county = clean(b.get("county"), 80);
        String nat = clean(b.get("nativePlace"), 100);
        boolean done = country != null && prov != null && city != null && addr != null;
        jdbc.update("INSERT INTO sys_user_profile(user_id,country_code,country_name,province,city,county,address,native_place,done) VALUES(?,?,?,?,?,?,?,?,?) "
                + "ON DUPLICATE KEY UPDATE country_code=VALUES(country_code),country_name=VALUES(country_name),province=VALUES(province),city=VALUES(city),county=VALUES(county),"
                + "address=VALUES(address),native_place=VALUES(native_place),done=VALUES(done)",
                id, code, country, prov, city, county, addr, nat, done ? 1 : 0);
        if (!done) throw new BizException("国别、省/州、市、家庭住址为必填（县/区可以不填）");
        return Result.ok(ext(id, false));
    }

    /** 生成新的 2FA 备用恢复码（旧码全部作废）：需要当前密码和一个有效的 6 位验证码。 */
    @PostMapping("/recovery")
    public Result<Map<String, Object>> newRecovery(@RequestBody Map<String, String> b) {
        long id = CurrentUser.get().getUserId();
        if (kv.get("reveal:lock:" + id) != null) throw new BizException("验证失败次数过多，请 10 分钟后再试");
        Map<String, Object> u = jdbc.queryForMap("SELECT password, twofa_enabled, twofa_secret FROM sys_user WHERE id=?", id);
        if (((Number) u.get("twofa_enabled")).intValue() != 1) throw new BizException("请先绑定两步验证（2FA）后再生成备用恢复码");
        String code = b.get("code") == null ? "" : b.get("code").trim();
        boolean ok = b.get("password") != null && encoder.matches(b.get("password"), (String) u.get("password"))
                && TotpUtil.verify((String) u.get("twofa_secret"), code);
        if (!ok) {
            if (kv.incr("reveal:fail:" + id, java.time.Duration.ofMinutes(10)) >= 5) { kv.set("reveal:lock:" + id, "1", java.time.Duration.ofMinutes(10)); kv.del("reveal:fail:" + id); }
            throw new BizException("密码或验证码不正确");
        }
        kv.del("reveal:fail:" + id);
        return Result.ok(Map.of("codes", recovery.regenerate(id)));
    }

    /** 本人修改基础信息：姓名、性别、身份证号、手机号（打码值表示未改动）。 */
    @PutMapping("/basic")
    @Transactional
    public Result<Void> saveBasic(@RequestBody Map<String, Object> b) {
        long id = CurrentUser.get().getUserId();
        Map<String, Object> u = jdbc.queryForMap("SELECT real_name, gender, id_card, phone, demo_flag FROM sys_user WHERE id=?", id);
        if (((Number) u.get("demo_flag")).intValue() == 1) throw new BizException("演示账号的个人信息不能修改");
        String name = clean(b.get("realName"), 50);
        AccountRules.checkRealName(name);
        String gender = clean(b.get("gender"), 1);
        if (gender != null && !gender.matches("[MF]")) throw new BizException("性别只能是男或女");
        String idCard = clean(b.get("idCard"), 18), phone = clean(b.get("phone"), 11);
        if (idCard != null && idCard.contains("*")) idCard = (String) u.get("id_card");
        else if (idCard != null) idCard = idCard.toUpperCase();
        if (phone != null && phone.contains("*")) phone = (String) u.get("phone");
        if (!java.util.Objects.equals(idCard, u.get("id_card"))) AccountRules.checkIdCard(idCard);
        AccountRules.checkPhone(phone);
        rules.requireFree("手机号", phone, id);
        rules.requireFree("身份证号", idCard, id);
        jdbc.update("UPDATE sys_user SET real_name=?, gender=?, id_card=?, phone=? WHERE id=?", name, gender, idCard, phone, id);
        chat.syncAll();
        return Result.ok();
    }

    /** 点小眼睛：输入当前密码，开了 2FA 的账号还要输入 6 位验证码，通过后返回敏感信息明文（前端只在内存里短暂显示）。 */
    @PostMapping("/reveal")
    public Result<Map<String, Object>> reveal(@RequestBody Map<String, String> b) {
        long id = CurrentUser.get().getUserId();
        if (kv.get("reveal:lock:" + id) != null) throw new BizException("验证失败次数过多，请 10 分钟后再试");
        Map<String, Object> u = jdbc.queryForMap("SELECT password, twofa_enabled, twofa_secret, id_card, phone FROM sys_user WHERE id=?", id);
        boolean ok = b.get("password") != null && encoder.matches(b.get("password"), (String) u.get("password"));
        boolean need2fa = ((Number) u.get("twofa_enabled")).intValue() == 1;
        if (ok && need2fa) {
            String code = b.get("code") == null ? "" : b.get("code").trim();
            if (code.isEmpty()) throw new BizException("该账号已开启 2FA，请输入验证器中的 6 位验证码");
            ok = TotpUtil.verify((String) u.get("twofa_secret"), code);
        }
        if (!ok) {
            if (kv.incr("reveal:fail:" + id, java.time.Duration.ofMinutes(10)) >= 5) { kv.set("reveal:lock:" + id, "1", java.time.Duration.ofMinutes(10)); kv.del("reveal:fail:" + id); }
            throw new BizException("密码或验证码不正确");
        }
        kv.del("reveal:fail:" + id);
        Map<String, Object> out = new LinkedHashMap<>(ext(id, true));
        out.put("idCard", u.get("id_card"));
        out.put("phone", u.get("phone"));
        out.put("seconds", 120);
        return Result.ok(out);
    }

    private static final Set<String> IMG = Set.of("png", "jpg", "jpeg", "webp", "gif");

    @PostMapping(value = "/avatar", consumes = "multipart/form-data")
    public Result<Void> setAvatar(@RequestParam("file") MultipartFile f) throws IOException {
        long id = CurrentUser.get().getUserId();
        String name = f.getOriginalFilename() == null ? "a.png" : f.getOriginalFilename();
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase() : "";
        if (!IMG.contains(ext)) throw new BizException("头像只支持 png / jpg / webp / gif 图片");
        if (f.getSize() > 3L * 1024 * 1024) throw new BizException("头像不能超过 3 MB");
        long fid = chat.storeAttachment(f.getBytes(), ext);
        jdbc.update("INSERT INTO sys_user_profile(user_id,avatar_file_id) VALUES(?,?) ON DUPLICATE KEY UPDATE avatar_file_id=VALUES(avatar_file_id)", id, fid);
        return Result.ok();
    }

    /** 任何登录用户都能看别人的头像（聊天、列表里显示用）。 */
    @GetMapping("/avatar/{userId}")
    public ResponseEntity<byte[]> avatar(@PathVariable long userId) throws IOException {
        List<Long> l = jdbc.queryForList("SELECT avatar_file_id FROM sys_user_profile WHERE user_id=? AND avatar_file_id IS NOT NULL", Long.class, userId);
        if (l.isEmpty()) return ResponseEntity.notFound().build();
        ChatService.Download d = chat.readStored(l.get(0), "avatar");
        return ResponseEntity.ok().header("X-Content-Type-Options", "nosniff").header("Cache-Control", "private, max-age=300")
                .contentType(org.springframework.http.MediaType.parseMediaType(d.mime())).body(d.data());
    }

    private void validateNew(String name, Long uid) {
        AccountRules.checkUsername(name);
        if (name.equalsIgnoreCase(CurrentUser.get().getUsername())) throw new BizException("新个人ID 不能与当前相同");
        if (name.toUpperCase().startsWith("CL") && name.length() == 18 && name.substring(2).matches("[0-9A-Fa-f]{16}")) {
            throw new BizException("该格式为系统自动分配的初始ID，请换一个");
        }
        if (rules.taken(name, uid) || rules.frozen(name, uid)) throw new BizException("该个人ID 已被使用，请换一个");
    }

    @PostMapping("/username/check")
    public Result<Map<String, Object>> check(@RequestBody Map<String, String> b) {
        try {
            validateNew(b.get("username"), CurrentUser.get().getUserId());
            return Result.ok(Map.of("available", true, "message", "该个人ID 可以使用"));
        } catch (BizException e) {
            return Result.ok(Map.of("available", false, "message", e.getMessage()));
        }
    }

    @PostMapping("/username")
    @Transactional
    public Result<Map<String, Object>> change(@RequestBody Map<String, String> b) {
        Long id = CurrentUser.get().getUserId();
        String old = CurrentUser.get().getUsername();
        if ("admin".equals(old)) throw new BizException("内置管理员的个人ID 不能修改");
        Map<String, Object> u = jdbc.queryForMap("SELECT username_changed_at, demo_flag FROM sys_user WHERE id=?", id);
        if (((Number) u.get("demo_flag")).intValue() == 1) throw new BizException("演示账号的个人ID 不能修改");
        if (u.get("username_changed_at") != null) {
            LocalDateTime next = Times.ldt(u.get("username_changed_at")).plusDays(CHANGE_DAYS);
            if (next.isAfter(LocalDateTime.now())) throw new BizException("个人ID 每 " + CHANGE_DAYS + " 天只能修改一次，下次可修改时间：" + next.toString().replace('T', ' ').substring(0, 16));
        }
        String name = b.get("username");
        validateNew(name, id);
        // 所有以个人ID 为外键的业务字段（创建人、审批人、站内信、聊天、云盘……）一并迁移；审计类日志保留当时的ID
        List<Map<String, Object>> cols = jdbc.queryForList("SELECT TABLE_NAME t, COLUMN_NAME c FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() "
                + "AND DATA_TYPE IN ('varchar','char') AND TABLE_NAME NOT IN ('sys_user','sys_op_log','sys_login_log','sys_username_history') "
                + "AND (COLUMN_NAME LIKE '%\\_by' OR COLUMN_NAME IN ('username','owner','sender','submitter','organizer','sales_owner','assignee'))");
        for (Map<String, Object> c : cols) {
            jdbc.update("UPDATE `" + c.get("t") + "` SET `" + c.get("c") + "`=? WHERE `" + c.get("c") + "`=?", name, old);
        }
        jdbc.update("UPDATE sys_user SET username=?, username_changed_at=NOW() WHERE id=?", name, id);
        jdbc.update("INSERT INTO sys_username_history(user_id,old_name,new_name,changed_at,frozen_until) VALUES(?,?,?,NOW(),DATE_ADD(NOW(), INTERVAL ? DAY))", id, old, name, FREEZE_DAYS);
        return Result.ok(Map.of("username", name, "token", authService.reissue(id)));
    }
}
