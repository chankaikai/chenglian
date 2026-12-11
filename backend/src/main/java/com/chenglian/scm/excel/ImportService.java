package com.chenglian.scm.excel;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chenglian.scm.common.BizException;
import com.chenglian.scm.security.CurrentUser;
import com.chenglian.scm.system.entity.*;
import com.chenglian.scm.system.mapper.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.*;

/**
 * 数据导入：先试运行校验，全部通过后才真正写入（任何一行有错就整批不导入）。
 * 编码已存在时按「更新」处理；受控字段（物料标准成本、代理商信用额度、供应商绩效等级）不会被导入覆盖。
 */
@Service
@RequiredArgsConstructor
public class ImportService {

    public static final String DEFAULT_PASSWORD = "Chenglian@123";

    public record Spec(String key, String title, String[] roles, List<String> headers, List<String> example, List<String[]> notes) {
    }

    public record RowError(String row, String message) {
    }

    public record Report(String title, boolean dryRun, boolean committed, int total, int created, int updated, List<RowError> errors) {
    }

    private record Plan(boolean create, Runnable apply) {
    }

    private final SysUserMapper userMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleMapper roleMapper;
    private final SysDeptMapper deptMapper;
    private final com.chenglian.scm.system.service.EmpNoService empNos;
    private final PasswordEncoder encoder;


    public List<Spec> specs() {
        return List.of(
                new Spec("users", "用户", new String[]{"ADMIN"},
                        List.of("账号*", "姓名*", "手机", "邮箱", "部门名称", "角色", "状态"),
                        List.of("zhangsan", "张三", "13700000000", "zs@example.com", "采购部", "采购员、采购主管", "启用"),
                        List.of(new String[]{"账号", "唯一；已存在则更新姓名、联系方式、部门、角色和状态，不改密码"},
                                new String[]{"角色", "填角色名称或编码，多个用顿号、逗号分隔"},
                                new String[]{"初始密码", "新用户统一为 " + DEFAULT_PASSWORD + "，请通知本人登录后修改"})));
    }

    public Spec spec(String key) {
        return specs().stream().filter(s -> s.key().equals(key)).findFirst().orElseThrow(() -> new BizException(404, "没有这个导入类型"));
    }

    public Spec authorized(String key) {
        Spec s = spec(key);
        if (!CurrentUser.has(s.roles())) {
            throw new BizException(403, "你没有导入「" + s.title() + "」的权限");
        }
        return s;
    }

    @Transactional
    public Report run(String key, MultipartFile file, boolean dryRun) throws IOException {
        Spec spec = authorized(key);
        if (file == null || file.isEmpty()) {
            throw new BizException("请选择要导入的文件");
        }
        List<Map<String, String>> rows = ExcelKit.read(file.getInputStream());
        for (String h : spec.headers()) {
            String name = h.replaceAll("\\*$", "");
            if (!rows.isEmpty() && !rows.get(0).containsKey(name)) {
                throw new BizException("缺少列「" + name + "」，请使用系统提供的模板");
            }
        }
        if (rows.isEmpty()) {
            throw new BizException("没有读到数据行（第 2 行示例请删除后从第 2 行开始填写）");
        }
        List<RowError> errors = new ArrayList<>();
        List<Plan> plans = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Map<String, String> r : rows) {
            String no = r.get("_row");
            try {
                String id = r.get(key.equals("users") ? "账号" : "编码");
                if (id == null || id.isBlank()) {
                    throw new BizException(key.equals("users") ? "账号不能为空" : "编码不能为空");
                }
                if (!seen.add(id.strip().toLowerCase())) {   // 数据库账号不区分大小写，Zhangsan 和 zhangsan 算同一个
                    throw new BizException("「" + id + "」在文件里重复出现");
                }
                plans.add(switch (key) {
                    default -> user(r);
                });
            } catch (BizException e) {
                errors.add(new RowError("第 " + no + " 行", e.getMessage()));
            }
        }
        int created = (int) plans.stream().filter(Plan::create).count();
        int updated = plans.size() - created;
        boolean commit = !dryRun && errors.isEmpty();
        if (commit) {
            plans.forEach(p -> p.apply().run());
        }
        return new Report(spec.title(), dryRun, commit, rows.size(), created, updated, errors);
    }

    // ---------- 各类型 ----------

    private Plan user(Map<String, String> r) {
        String username = r.get("账号");
        SysUser old = userMapper.selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username));
        if (old == null) {
            com.chenglian.scm.system.service.AccountRules.checkUsername(username);   // 新账号和手工新增用同一套规则；已有账号不重新卡格式
        }
        SysUser u = old == null ? new SysUser() : old;
        u.setUsername(username);
        u.setRealName(need(r, "姓名", 64).strip());
        com.chenglian.scm.system.service.AccountRules.checkRealName(u.getRealName());
        u.setPhone(lim(r.get("手机"), 32, "手机"));
        com.chenglian.scm.system.service.AccountRules.checkPhone(u.getPhone());
        u.setEmail(lim(r.get("邮箱"), 128, "邮箱"));
        com.chenglian.scm.system.service.AccountRules.checkEmail(u.getEmail());
        String dept = r.get("部门名称");
        if (dept != null && !dept.isBlank()) {
            SysDept d = deptMapper.selectOne(new LambdaQueryWrapper<SysDept>().eq(SysDept::getName, dept).last("LIMIT 1"));
            if (d == null) {
                throw new BizException("部门「" + dept + "」不存在");
            }
            u.setDeptId(d.getId());
        } else if (u.getDeptId() == null) {
            u.setDeptId(1L); // 没填部门：进入默认部门
        }
        Integer st = status(r, old == null ? 1 : u.getStatus());
        if ("admin".equals(username) && st != 1) {
            throw new BizException("内置管理员账号不能停用");
        }
        if (old != null && st != 1 && old.getId().equals(CurrentUser.get().getUserId())) {
            throw new BizException("不能停用自己的账号，否则你会被锁在系统外面");
        }
        u.setStatus(st);
        List<Long> roleIds = null;
        String roles = r.get("角色");
        if (roles != null && !roles.isBlank()) {
            roleIds = new ArrayList<>();
            for (String n : roles.split("[、,，;；\\s]+")) {
                if (n.isBlank()) {
                    continue;
                }
                SysRole role = roleMapper.selectOne(new LambdaQueryWrapper<SysRole>().and(q -> q.eq(SysRole::getName, n).or().eq(SysRole::getCode, n)).last("LIMIT 1"));
                if (role == null) {
                    throw new BizException("角色「" + n + "」不存在");
                }
                roleIds.add(role.getId());
            }
        }
        if (old == null && (roleIds == null || roleIds.isEmpty())) {
            throw new BizException("新用户必须填写角色，否则登录后什么都看不到");
        }
        if (old != null && "admin".equals(username) && roleIds != null
                && roleMapper.selectList(new LambdaQueryWrapper<SysRole>().in(SysRole::getId, roleIds)).stream().noneMatch(x -> "ADMIN".equals(x.getCode()))) {
            throw new BizException("内置管理员账号必须保留管理员角色");
        }
        final List<Long> rid = roleIds;
        return new Plan(old == null, () -> {
            if (old == null) {
                u.setPassword(encoder.encode(DEFAULT_PASSWORD));
                u.setEmpNo(empNos.next());
                u.setLoginFailCount(0);
                u.setMustChangePwd(1);
                u.setDemoFlag(0);
                userMapper.insert(u);
            } else {
                userMapper.updateById(u);
            }
            if (rid != null) {
                userRoleMapper.delete(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, u.getId()));
                rid.stream().distinct().forEach(x -> userRoleMapper.insert(new SysUserRole(null, u.getId(), x)));
            }
        });
    }

    // ---------- 解析工具 ----------

    private String need(Map<String, String> r, String col, int max) {
        String v = r.get(col);
        if (v == null || v.isBlank()) {
            throw new BizException(col + "不能为空");
        }
        return lim(v, max, col);
    }

    private String lim(String v, int max, String col) {
        if (v == null || v.isBlank()) {
            return null;
        }
        if (v.length() > max) {
            throw new BizException(col + "太长（最多 " + max + " 个字符）");
        }
        return v;
    }

    private BigDecimal dec(Map<String, String> r, String col, BigDecimal dft, boolean allowNeg) {
        String v = r.get(col);
        if (v == null || v.isBlank()) {
            return dft;
        }
        try {
            BigDecimal d = new BigDecimal(v.replace(",", ""));
            if (!allowNeg && d.signum() < 0) {
                throw new BizException(col + "不能为负数");
            }
            return d;
        } catch (NumberFormatException e) {
            throw new BizException(col + "「" + v + "」不是有效的数字");
        }
    }

    private Integer intv(Map<String, String> r, String col, Integer dft) {
        String v = r.get(col);
        if (v == null || v.isBlank()) {
            return dft;
        }
        try {
            int i = new BigDecimal(v).intValueExact();
            if (i < 0) {
                throw new BizException(col + "不能为负数");
            }
            return i;
        } catch (ArithmeticException | NumberFormatException e) {
            throw new BizException(col + "「" + v + "」需要是整数");
        }
    }

    private Integer yn(Map<String, String> r, String col, Integer dft) {
        String v = r.get(col);
        if (v == null || v.isBlank()) {
            return dft;
        }
        if (List.of("是", "Y", "y", "1", "true").contains(v)) {
            return 1;
        }
        if (List.of("否", "N", "n", "0", "false").contains(v)) {
            return 0;
        }
        throw new BizException(col + "只能填「是」或「否」");
    }

    private Integer status(Map<String, String> r, Integer dft) {
        String v = r.get("状态");
        if (v == null || v.isBlank()) {
            return dft;
        }
        if (List.of("启用", "1").contains(v)) {
            return 1;
        }
        if (List.of("停用", "0").contains(v)) {
            return 0;
        }
        throw new BizException("状态只能填「启用」或「停用」");
    }
}
