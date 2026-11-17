package com.chenglian.scm.system;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chenglian.scm.system.entity.SysRole;
import com.chenglian.scm.system.entity.SysUser;
import com.chenglian.scm.system.entity.SysUserRole;
import com.chenglian.scm.system.mapper.SysRoleMapper;
import com.chenglian.scm.system.mapper.SysUserMapper;
import com.chenglian.scm.system.mapper.SysUserRoleMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** 首次启动时创建管理员账号（密码用 BCrypt 加密，避免在 SQL 中写死） */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminInitializer implements ApplicationRunner {

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final PasswordEncoder encoder;

    @Value("${scm.admin.username}")
    private String username;
    @Value("${scm.admin.initial-password}")
    private String initialPassword;
    @Value("${scm.admin.id-card:}")
    private String idCard;
    @Value("${scm.admin.phone:}")
    private String phone;

    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Override
    public void run(ApplicationArguments args) {
        Long exists = userMapper.selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username));
        if (exists > 0) {
            fillContact();
            return;
        }
        SysUser u = new SysUser();
        u.setUsername(username);
        u.setPassword(encoder.encode(initialPassword));
        u.setRealName("系统管理员");
        u.setDeptId(1L);
        u.setStatus(1);
        u.setLoginFailCount(0);
        u.setEmpNo("A0001");
        u.setPosition("系统管理员");
        userMapper.insert(u);
        SysRole admin = roleMapper.selectOne(new LambdaQueryWrapper<SysRole>().eq(SysRole::getCode, "ADMIN"));
        if (admin != null) {
            userRoleMapper.insert(new SysUserRole(null, u.getId(), admin.getId()));
        }
        fillContact();
        log.info("已创建初始管理员账号 {}，请登录后立即修改密码", username);
    }

    /** 命令提示框要核验管理员的身份证号/手机号：通过 ADMIN_ID_CARD、ADMIN_PHONE 环境变量补全（只补空缺，不覆盖已有值） */
    private void fillContact() {
        if (!idCard.isBlank()) jdbc.update("UPDATE sys_user SET id_card=? WHERE username=? AND (id_card IS NULL OR id_card='')", idCard.trim().toUpperCase(), username);
        if (!phone.isBlank()) jdbc.update("UPDATE sys_user SET phone=? WHERE username=? AND (phone IS NULL OR phone='')", phone.trim(), username);
    }
}
