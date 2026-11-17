package com.chenglian.scm.excel;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chenglian.scm.system.entity.*;
import com.chenglian.scm.system.mapper.*;
import com.chenglian.scm.system.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 所有可导出数据集的注册表。权限与各模块查看页面保持一致，敏感列另有字段级限制。 */
@Component
@RequiredArgsConstructor
public class Datasets {

    private static final String[] ADMIN = {"ADMIN"};
    private static final String[] BUYER = {"ADMIN", "BUYER"};
    private static final String[] SUPPLIER_SIDE = {"ADMIN", "BUYER", "SUPPLIER"};
    private static final String[] WMS = {"ADMIN", "BUYER", "WH_ADMIN"};

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysDeptMapper deptMapper;
    private final SysOpLogMapper opLogMapper;
    private final SysLoginLogMapper loginLogMapper;
    private final AuthService authService;
    private final JdbcTemplate jdbc;

    private static String[] cat(String[]... arrs) {
        return Stream.of(arrs).flatMap(Stream::of).distinct().toArray(String[]::new);
    }

    private static LambdaQueryWrapper<SysOpLog> opWrap(Map<String, String> f) {
        LambdaQueryWrapper<SysOpLog> w = new LambdaQueryWrapper<SysOpLog>().orderByDesc(SysOpLog::getId).last("LIMIT " + ExcelKit.MAX_EXPORT_ROWS);
        if (f.get("keyword") != null && !f.get("keyword").isBlank()) {
            w.and(q -> q.like(SysOpLog::getUsername, f.get("keyword")).or().like(SysOpLog::getUri, f.get("keyword")));
        }
        if (f.get("from") != null && !f.get("from").isBlank()) {
            w.ge(SysOpLog::getCreatedAt, LocalDate.parse(f.get("from")).atStartOfDay());
        }
        if (f.get("to") != null && !f.get("to").isBlank()) {
            w.lt(SysOpLog::getCreatedAt, LocalDate.parse(f.get("to")).plusDays(1).atStartOfDay());
        }
        return w;
    }

    public List<ExportDataset> all() {
        List<ExportDataset> l = new ArrayList<>();
        String sys = "系统";
        addBusiness(l);

        l.add(users(sys));
        l.add(new SimpleDataset("roles", "角色", sys, ADMIN, List.of("编码", "名称", "说明", "数据范围"), fl -> roleMapper.selectList(null).stream().map(r -> List.<Object>of(nz(r.getCode()), nz(r.getName()), nz(r.getDescription()), nz(r.getDataScope()))).collect(Collectors.toList())));
        l.add(new SimpleDataset("op-logs", "操作日志", sys, ADMIN, List.of("时间", "账号", "方法", "接口", "结果", "耗时(ms)", "IP", "IP归属地"), fl ->
                opLogMapper.selectList(opWrap(fl)).stream().map(o -> List.<Object>of(str(o.getCreatedAt()), nz(o.getUsername()),
                        nz(o.getHttpMethod()), nz(o.getUri()), o.getSuccess() != null && o.getSuccess() == 1 ? "成功" : "失败",
                        o.getCostMs() == null ? 0 : o.getCostMs(), nz(o.getIp()), nz(o.getIpRegion()))).collect(Collectors.toList())));
        l.add(new SimpleDataset("login-logs", "登录日志", sys, ADMIN, List.of("时间", "账号", "结果", "说明", "IP", "IP归属地"), fl -> {
            LambdaQueryWrapper<SysLoginLog> w = new LambdaQueryWrapper<SysLoginLog>().orderByDesc(SysLoginLog::getId).last("LIMIT " + ExcelKit.MAX_EXPORT_ROWS);
            if (fl.get("keyword") != null && !fl.get("keyword").isBlank()) {
                w.like(SysLoginLog::getUsername, fl.get("keyword"));
            }
            if (fl.get("from") != null && !fl.get("from").isBlank()) {
                w.ge(SysLoginLog::getCreatedAt, LocalDate.parse(fl.get("from")).atStartOfDay());
            }
            if (fl.get("to") != null && !fl.get("to").isBlank()) {
                w.lt(SysLoginLog::getCreatedAt, LocalDate.parse(fl.get("to")).plusDays(1).atStartOfDay());
            }
            return loginLogMapper.selectList(w).stream().map(o -> List.<Object>of(str(o.getCreatedAt()), nz(o.getUsername()),
                    o.getSuccess() != null && o.getSuccess() == 1 ? "成功" : "失败", nz(o.getMessage()), nz(o.getIp()), nz(o.getIpRegion()))).collect(Collectors.toList());
        }));
        return l;
    }

    public Optional<ExportDataset> find(String key) {
        return all().stream().filter(d -> d.key().equals(key)).findFirst();
    }

    private ExportDataset users(String group) {
        return new SimpleDataset("users", "用户", group, ADMIN, List.of("账号", "姓名", "手机", "邮箱", "部门", "角色", "状态", "最近登录时间"), fl -> {
            LambdaQueryWrapper<SysUser> w = new LambdaQueryWrapper<SysUser>().orderByAsc(SysUser::getId).last("LIMIT " + ExcelKit.MAX_EXPORT_ROWS);
            if (fl.get("keyword") != null && !fl.get("keyword").isBlank()) {
                w.and(x -> x.like(SysUser::getUsername, fl.get("keyword")).or().like(SysUser::getRealName, fl.get("keyword")));
            }
            Map<Long, String> depts = deptMapper.selectList(null).stream().collect(Collectors.toMap(SysDept::getId, SysDept::getName, (x, y) -> x));
            return userMapper.selectList(w).stream().map(u -> List.<Object>of(nz(u.getUsername()), nz(u.getRealName()), nz(u.getPhone()),
                    nz(u.getEmail()), u.getDeptId() == null ? "" : depts.getOrDefault(u.getDeptId(), ""),
                    authService.rolesOf(u.getId()).stream().map(SysRole::getName).collect(Collectors.joining("、")),
                    u.getStatus() != null && u.getStatus() == 1 ? "启用" : "停用", str(u.getLastLoginAt()))).collect(Collectors.toList());
        });
    }

    /** 业务数据集：按表直接取数，各表在后续版本逐步登记（见 DatasetsBiz） */
    private void addBusiness(List<ExportDataset> l) {
        DatasetsBiz.register(l, jdbc);
    }

    private static String str(Object o) {
        if (o == null) {
            return "";
        }
        String s = o.toString().replace('T', ' ');
        return s.length() > 19 ? s.substring(0, 19) : s;
    }

    private static String nz(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static Object num(Object o) {
        return o instanceof Number ? o : (o == null ? 0 : new java.math.BigDecimal(String.valueOf(o)));
    }
}
