package com.chenglian.scm.security;

import com.chenglian.scm.common.BizException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Arrays;

/** 当前登录用户的便捷访问 */
public final class CurrentUser {
    private CurrentUser() {
    }

    public static LoginUser get() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a != null && a.getPrincipal() instanceof LoginUser u) {
            return u;
        }
        throw new BizException(401, "登录已过期，请重新登录");
    }

    public static boolean has(String... roles) {
        LoginUser u = get();
        return Arrays.stream(roles).anyMatch(u.getRoles()::contains);
    }

    /** 没有任一角色则拒绝 */
    public static void require(String... roles) {
        if (!has(roles)) {
            throw new BizException(403, "没有权限执行此操作");
        }
    }
}
