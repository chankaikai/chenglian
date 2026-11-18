package com.chenglian.scm.sc;

import com.chenglian.scm.common.BizException;
import com.chenglian.scm.common.Result;
import com.chenglian.scm.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/** 四个角色都能调用的公共接口：下拉选项、公告 */
@RestController
@RequestMapping("/api/sc/common")
@RequiredArgsConstructor
public class CommonController {

    private final JdbcTemplate jdbc;

    /** 下拉选项：返回 [{value,label}]。供应商账号、仓库负责人等涉及人员的选项只有管理员能取 */
    @GetMapping("/options")
    public Result<List<Map<String, Object>>> options(@RequestParam String kind) {
        String sql;
        switch (kind) {
            case "supplier":
                sql = "SELECT id value, CONCAT(code,' ',name) label FROM bd_supplier WHERE deleted=0 ORDER BY code";
                break;
            case "category":
                sql = "SELECT id value, CONCAT(code,' ',name) label FROM bd_category WHERE deleted=0 ORDER BY sort_no, id";
                break;
            case "spu":
                sql = "SELECT id value, CONCAT(code,' ',name) label FROM bd_spu WHERE deleted=0 ORDER BY code";
                break;
            case "sku":
                sql = "SELECT k.id value, CONCAT(k.code,' ',p.name,IFNULL(CONCAT(' / ',k.spec),'')) label FROM bd_sku k JOIN bd_spu p ON p.id=k.spu_id WHERE k.deleted=0 AND k.status='ENABLED' ORDER BY k.code";
                break;
            case "warehouse":
                sql = "SELECT id value, CONCAT(code,' ',name) label FROM bd_warehouse WHERE deleted=0 AND status='ENABLED' ORDER BY code";
                break;
            case "location":
                sql = "SELECT l.id value, CONCAT(w.name,' / ',l.code) label FROM bd_location l JOIN bd_warehouse w ON w.id=l.warehouse_id WHERE l.deleted=0 ORDER BY w.code, l.code";
                break;
            case "supplierUser":
                CurrentUser.require("ADMIN");
                sql = roleUsers("SUPPLIER");
                break;
            case "whUser":
                CurrentUser.require("ADMIN");
                sql = roleUsers("WH_ADMIN");
                break;
            default:
                throw new BizException("不支持的选项类型");
        }
        return Result.ok(jdbc.queryForList(sql));
    }

    private static String roleUsers(String role) {
        return "SELECT u.id value, CONCAT(u.real_name,'（',u.username,'）') label FROM sys_user u JOIN sys_user_role ur ON ur.user_id=u.id JOIN sys_role r ON r.id=ur.role_id "
                + "WHERE r.code='" + role + "' AND u.deleted=0 AND u.status=1 ORDER BY u.username";
    }

    /** 当前用户可见的公告：发给全员或发给自己角色的，置顶在前 */
    @GetMapping("/notices")
    public Result<Map<String, Object>> notices(@RequestParam(defaultValue = "1") long current, @RequestParam(defaultValue = "10") long size) {
        List<String> roles = CurrentUser.get().getRoles();
        StringBuilder in = new StringBuilder();
        List<Object> args = new ArrayList<>();
        for (String r : roles) {
            in.append(in.length() == 0 ? "?" : ",?");
            args.add(r);
        }
        String where = "deleted=0 AND status='PUBLISHED' AND (target_role IS NULL OR target_role='' OR target_role IN (" + (in.length() == 0 ? "''" : in) + "))";
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM sys_notice WHERE " + where, Long.class, args.toArray());
        args.add(Math.max(0, (current - 1) * size));
        args.add(Math.min(100, Math.max(1, size)));
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id, title, content, target_role, pinned, created_by, created_at FROM sys_notice WHERE " + where
                + " ORDER BY pinned DESC, id DESC LIMIT ?,?", args.toArray());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("records", TableCrud.camelRows(rows));
        out.put("total", total == null ? 0 : total);
        return Result.ok(out);
    }
}
