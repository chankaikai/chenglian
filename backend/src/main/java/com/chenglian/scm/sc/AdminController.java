package com.chenglian.scm.sc;

import com.chenglian.scm.common.BizException;
import com.chenglian.scm.common.Result;
import com.chenglian.scm.message.MessageService;
import com.chenglian.scm.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.*;

/** 系统管理员的业务管理：主数据（表驱动增删改查）+ 供应商账号绑定 + 资质审核 + 公告发布 */
@RestController
@RequestMapping("/api/sc/admin")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    private final MasterEntities ents;
    private final TableCrud crud;
    private final JdbcTemplate jdbc;
    private final MessageService messages;

    @GetMapping("/{entity}")
    public Result<Map<String, Object>> list(@PathVariable String entity, @RequestParam Map<String, String> q) {
        return Result.ok(crud.page(ents.get(entity), q));
    }

    @GetMapping("/{entity}/{id}")
    public Result<Map<String, Object>> get(@PathVariable String entity, @PathVariable long id) {
        return Result.ok(crud.get(ents.get(entity), id));
    }

    @PostMapping("/{entity}")
    @Transactional
    public Result<Map<String, Object>> create(@PathVariable String entity, @RequestBody Map<String, Object> body) {
        Ent e = ents.get(entity);
        long id = crud.create(e, body);
        if ("notice".equals(entity)) publishNotice(id);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        return Result.ok(out);
    }

    @PutMapping("/{entity}/{id}")
    @Transactional
    public Result<Void> update(@PathVariable String entity, @PathVariable long id, @RequestBody Map<String, Object> body) {
        crud.update(ents.get(entity), id, body);
        return Result.ok();
    }

    @DeleteMapping("/{entity}/{id}")
    public Result<Void> delete(@PathVariable String entity, @PathVariable long id) {
        crud.delete(ents.get(entity), id);
        return Result.ok();
    }

    /** 给供应商关联登录账号：提交的账号全部绑定到该供应商，原来绑定但不在列表里的解除绑定 */
    @PostMapping("/supplier/{id}/bind-users")
    @Transactional
    public Result<Void> bindUsers(@PathVariable long id, @RequestBody Map<String, Object> body) {
        crud.get(ents.get("supplier"), id);
        List<Long> ids = new ArrayList<>();
        Object o = body.get("userIds");
        if (o instanceof List<?> l) {
            for (Object x : l) if (x instanceof Number n) ids.add(n.longValue());
        }
        for (Long uid : ids) {
            Integer ok = jdbc.queryForObject("SELECT COUNT(*) FROM sys_user u JOIN sys_user_role ur ON ur.user_id=u.id JOIN sys_role r ON r.id=ur.role_id "
                    + "WHERE u.id=? AND u.deleted=0 AND r.code='SUPPLIER'", Integer.class, uid);
            if (ok == null || ok == 0) throw new BizException("只能关联「供应商」角色的账号");
            Long other = jdbc.queryForObject("SELECT COALESCE(MAX(supplier_id),0) FROM sys_user WHERE id=?", Long.class, uid);
            if (other != null && other != 0 && other != id) throw new BizException("账号已关联其他供应商，请先到那家供应商解除");
        }
        jdbc.update("UPDATE sys_user SET supplier_id=NULL WHERE supplier_id=?", id);
        for (Long uid : ids) jdbc.update("UPDATE sys_user SET supplier_id=? WHERE id=?", id, uid);
        return Result.ok();
    }

    /** 资质审核：通过或驳回（驳回必须写原因） */
    @PostMapping("/supplier-qual/{id}/review")
    public Result<Void> review(@PathVariable long id, @RequestBody Map<String, Object> body) {
        crud.get(ents.get("supplier-qual"), id);
        boolean pass = Boolean.TRUE.equals(body.get("pass")) || "true".equals(String.valueOf(body.get("pass")));
        String comment = body.get("comment") == null ? "" : String.valueOf(body.get("comment")).strip();
        if (!pass && comment.isEmpty()) throw new BizException("驳回资质必须填写原因");
        jdbc.update("UPDATE bd_supplier_qual SET status=?, review_comment=?, reviewer=?, reviewed_at=? WHERE id=?",
                pass ? "APPROVED" : "REJECTED", comment.isEmpty() ? null : comment, CurrentUser.get().getUsername(), Timestamp.valueOf(LocalDateTime.now()), id);
        return Result.ok();
    }

    private void publishNotice(long id) {
        Map<String, Object> n = jdbc.queryForMap("SELECT title, content, target_role, status FROM sys_notice WHERE id=?", id);
        if (!"PUBLISHED".equals(n.get("status"))) return;
        String title = "公告：" + n.get("title");
        String c = n.get("content") == null ? "" : String.valueOf(n.get("content"));
        if (c.length() > 120) c = c.substring(0, 120) + "…";
        String target = (String) n.get("target_role");
        Set<String> self = Set.of(CurrentUser.get().getUsername());
        for (String r : target == null || target.isBlank() ? List.of("ADMIN", "BUYER", "SUPPLIER", "WH_ADMIN") : List.of(target)) {
            messages.sendToRole(r, self, "INFO", title, c, null, null, null);
        }
    }
}
