package com.chenglian.scm.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 模块级访问拦截：不属于该业务入口的角色，调用它的接口（读和写）一律 403。
 * 各接口里「谁能做这个操作」的校验仍然保留，这里是第二道门，和前端 menuAccess.js 的 MODULES 保持一致。
 * 配置 scm.guard.module=false 可整体关闭（排查问题时用）。
 */
@Configuration
public class ModuleGuard implements WebMvcConfigurer {

    /** 接口路径前缀 → 允许的角色。四个角色各有自己的业务入口，管理员可进入全部 */
    private static final Map<String, List<String>> RULES = new LinkedHashMap<>();

    static {
        RULES.put("/api/sc/buyer/", List.of("ADMIN", "BUYER"));
        RULES.put("/api/sc/supplier/", List.of("ADMIN", "SUPPLIER"));
        RULES.put("/api/sc/wms/", List.of("ADMIN", "WH_ADMIN"));
        RULES.put("/api/sc/admin/", List.of("ADMIN"));
        RULES.put("/api/sc/common/", List.of("ADMIN", "BUYER", "SUPPLIER", "WH_ADMIN"));
    }

    @Value("${scm.guard.module:true}")
    private boolean enabled;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest req, HttpServletResponse resp, Object handler) throws Exception {
                if (!enabled || "OPTIONS".equals(req.getMethod())) return true;
                Authentication a = SecurityContextHolder.getContext().getAuthentication();
                if (a == null || !(a.getPrincipal() instanceof LoginUser u)) return true;   // 未登录由安全过滤器处理
                String uri = req.getRequestURI();
                for (Map.Entry<String, List<String>> e : RULES.entrySet()) {
                    if (uri.startsWith(e.getKey())) {
                        if (u.getRoles().stream().noneMatch(e.getValue()::contains)) {
                            resp.setStatus(403);
                            resp.setContentType("application/json;charset=UTF-8");
                            resp.getWriter().write("{\"code\":403,\"message\":\"你的岗位没有访问该模块的权限\"}");
                            return false;
                        }
                        break;
                    }
                }
                return true;
            }
        }).addPathPatterns("/api/**");
    }
}
