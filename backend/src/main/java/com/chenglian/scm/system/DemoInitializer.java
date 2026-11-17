package com.chenglian.scm.system;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chenglian.scm.system.entity.SysRole;
import com.chenglian.scm.system.entity.SysUser;
import com.chenglian.scm.system.entity.SysUserRole;
import com.chenglian.scm.system.mapper.SysRoleMapper;
import com.chenglian.scm.system.mapper.SysUserMapper;
import com.chenglian.scm.system.mapper.SysUserRoleMapper;
import com.chenglian.scm.system.service.EmpNoService;
import com.chenglian.scm.system.service.PersonGen;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.List;

/** 演示账号：每个角色一个，登录页可一键填入。演示账号不强制改密码，也不要求 2FA。可用 DEMO_ACCOUNTS=false 关闭。 */
@Slf4j
@Component
@Order(100)
@RequiredArgsConstructor
public class DemoInitializer implements ApplicationRunner {

    public static final String PASSWORD = "Demo@123456";

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final PasswordEncoder encoder;

    /** 演示账号所在部门：按角色归属，群组空间才会按部门自动建群 */
    private static final java.util.Map<String, Long> DEPT = java.util.Map.of(
            "BUYER", 2L, "WH_ADMIN", 3L, "SUPPLIER", 4L, "ADMIN", 5L);

    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    private final com.chenglian.scm.console.ServiceFlags flags;
    private final EmpNoService empNos;

    @Value("${scm.demo.enabled:true}")
    private boolean enabled;

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled || "1".equals(flags.get(com.chenglian.scm.console.ServiceFlags.DEMO_OFF, "0"))) {
            return;
        }
        seed();
    }

    /** 创建（缺失的）演示账号，返回新建数量；命令提示框的初始化后加载演示数据也会调用 */
    public int seed() {
        List<SysRole> roles = roleMapper.selectList(new LambdaQueryWrapper<SysRole>().orderByAsc(SysRole::getId));
        int n = 0;
        for (SysRole r : roles) {
            String name = "demo_" + r.getCode().toLowerCase();
            if (userMapper.selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, name)) > 0) {
                jdbc.update("UPDATE sys_user SET dept_id=? WHERE username=? AND demo_flag=1 AND dept_id=1", deptFor(r.getCode()), name);
                continue;
            }
            SysUser u = new SysUser();
            u.setUsername(name);
            u.setPassword(encoder.encode(PASSWORD));
            u.setRealName("演示·" + r.getName());
            ++n;
            String g = PersonGen.gender();
            u.setEmpNo(empNos.next());
            u.setGender(g);
            u.setIdCard(PersonGen.idCard(g, usedIds()));
            u.setPhone(PersonGen.phone(usedPhones()));
            u.setPosition(r.getName());
            u.setDeptId(deptFor(r.getCode()));
            u.setStatus(1);
            u.setLoginFailCount(0);
            u.setDemoFlag(1);
            u.setMustChangePwd(0);
            userMapper.insert(u);
            userRoleMapper.insert(new SysUserRole(null, u.getId(), r.getId()));
        }
        backfill();
        if (n > 0) {
            log.info("已创建 {} 个演示账号，统一密码 {}", n, PASSWORD);
        }
        return n;
    }

    private Long deptFor(String roleCode) {
        return DEPT.getOrDefault(roleCode, 1L);
    }

    private java.util.Set<String> usedIds() { return new java.util.HashSet<>(jdbc.queryForList("SELECT UPPER(id_card) FROM sys_user WHERE id_card IS NOT NULL", String.class)); }
    private java.util.Set<String> usedPhones() { return new java.util.HashSet<>(jdbc.queryForList("SELECT phone FROM sys_user WHERE phone IS NOT NULL", String.class)); }

    /** 已存在的演示账号补齐个人信息：旧的 DEMO001 式工号改成新规则，身份证、手机号、性别为空的随机补全 */
    private void backfill() {
        java.util.Set<String> ids = usedIds(), phones = usedPhones();
        for (java.util.Map<String, Object> r : jdbc.queryForList("SELECT id,emp_no,id_card,phone,gender FROM sys_user WHERE demo_flag=1 AND deleted=0 ORDER BY id")) {
            long id = ((Number) r.get("id")).longValue();
            String en = (String) r.get("emp_no"), ic = (String) r.get("id_card"), ph = (String) r.get("phone"), g = (String) r.get("gender");
            if (en == null || en.isBlank() || en.startsWith("DEMO")) jdbc.update("UPDATE sys_user SET emp_no=? WHERE id=?", empNos.next(), id);
            if (g == null || g.isBlank()) { g = PersonGen.gender(); jdbc.update("UPDATE sys_user SET gender=? WHERE id=?", g, id); }
            if (ic == null || ic.isBlank()) jdbc.update("UPDATE sys_user SET id_card=? WHERE id=?", PersonGen.idCard(g, ids), id);
            if (ph == null || ph.isBlank()) jdbc.update("UPDATE sys_user SET phone=? WHERE id=?", PersonGen.phone(phones), id);
            Integer has = jdbc.queryForObject("SELECT COUNT(*) FROM sys_user_profile WHERE user_id=? AND done=1", Integer.class, id);
            if (has == null || has == 0) {
                java.util.Map<String, String> p = PersonGen.profile();
                jdbc.update("INSERT INTO sys_user_profile(user_id,country_code,country_name,province,city,county,address,native_place,bank_name,bank_card,done) VALUES(?,'CN','中国',?,?,?,?,?,?,?,1) "
                                + "ON DUPLICATE KEY UPDATE country_code='CN',country_name='中国',province=VALUES(province),city=VALUES(city),county=VALUES(county),address=VALUES(address),native_place=VALUES(native_place),bank_name=VALUES(bank_name),bank_card=VALUES(bank_card),done=1",
                        id, p.get("province"), p.get("city"), p.get("county"), p.get("address"), p.get("nativePlace"), p.get("bankName"), p.get("bankCard"));
            }
        }
    }
}
