package com.chenglian.scm.common;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 通用增删改查基类。子类只需声明实体、关键字搜索列即可。
 * 删除均为逻辑删除，保留审计痕迹。
 */
public abstract class CrudController<T extends BaseEntity, M extends BaseMapper<T>> {

    @Autowired
    protected M mapper;

    /** 关键字模糊匹配的列名（数据库列） */
    protected abstract List<String> keywordColumns();

    /** 允许写入（新增/修改/删除）的角色代码，查询对所有登录用户开放 */
    protected abstract List<String> writeRoles();

    private void checkWrite() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        boolean ok = a != null && a.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .anyMatch(r -> writeRoles().contains(r.replaceFirst("^ROLE_", "")));
        if (!ok) throw new AccessDeniedException("无权限");
    }

    /** 子类可覆盖：保存前校验 */
    protected void beforeSave(T entity) {
    }

    @GetMapping
    public Result<Page<T>> page(@RequestParam(defaultValue = "1") long current,
                                @RequestParam(defaultValue = "10") long size,
                                @RequestParam(required = false) String keyword,
                                @RequestParam(required = false) Integer status) {
        QueryWrapper<T> w = new QueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            w.and(q -> {
                for (int i = 0; i < keywordColumns().size(); i++) {
                    if (i > 0) q.or();
                    q.like(keywordColumns().get(i), keyword.trim());
                }
            });
        }
        if (status != null) {
            w.eq("status", status);
        }
        w.orderByDesc("id");
        return Result.ok(mapper.selectPage(new Page<>(current, Math.min(size, 200)), w));
    }

    @GetMapping("/{id}")
    public Result<T> get(@PathVariable Long id) {
        T e = mapper.selectById(id);
        if (e == null) throw new BizException(404, "记录不存在或已被删除");
        return Result.ok(e);
    }

    @PostMapping
    public Result<T> create(@RequestBody T entity) {
        checkWrite();
        entity.setId(null);
        beforeSave(entity);
        mapper.insert(entity);
        return Result.ok(entity);
    }

    @PutMapping("/{id}")
    public Result<T> update(@PathVariable Long id, @RequestBody T entity) {
        checkWrite();
        if (mapper.selectById(id) == null) throw new BizException(404, "记录不存在或已被删除");
        entity.setId(id);
        beforeSave(entity);
        mapper.updateById(entity);
        return Result.ok(mapper.selectById(id));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        checkWrite();
        mapper.deleteById(id);
        return Result.ok();
    }
}
