package com.chenglian.scm.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.handler.MappedInterceptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 后端模块级拦截：岗位无权限的账号直接调接口也是 403 */
class ModuleGuardTest {

    /** 暴露受保护的拦截器列表 */
    static class Reg extends InterceptorRegistry {
        List<Object> all() { return getInterceptors(); }
    }

    private HandlerInterceptor guard() {
        ModuleGuard g = new ModuleGuard();
        ReflectionTestUtils.setField(g, "enabled", true);
        Reg reg = new Reg();
        g.addInterceptors(reg);
        return ((MappedInterceptor) reg.all().get(0)).getInterceptor();
    }

    private int call(String role, String method, String uri) throws Exception {
        if (role != null) {
            LoginUser u = new LoginUser(1L, "t", "测试", List.of(role));
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(u, null, List.of()));
        }
        MockHttpServletRequest req = new MockHttpServletRequest(method, uri);
        req.setRequestURI(uri);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        boolean pass = guard().preHandle(req, resp, new Object());
        return pass ? 200 : resp.getStatus();
    }

    @AfterEach
    void clear() { SecurityContextHolder.clearContext(); }

    @Test
    void ownerRoleAllowed() throws Exception {
        assertEquals(200, call("BUYER", "GET", "/api/sc/buyer/demands"));
        assertEquals(200, call("SUPPLIER", "POST", "/api/sc/supplier/quotes"));
        assertEquals(200, call("WH_ADMIN", "GET", "/api/sc/wms/stock"));
    }

    @Test
    void otherRoleForbidden() throws Exception {
        assertEquals(403, call("SUPPLIER", "GET", "/api/sc/buyer/demands"));
        assertEquals(403, call("BUYER", "GET", "/api/sc/wms/stock"));
        assertEquals(403, call("WH_ADMIN", "POST", "/api/sc/supplier/quotes"));
        assertEquals(403, call("BUYER", "POST", "/api/sc/admin/suppliers"));
    }

    @Test
    void adminSeesEverything() throws Exception {
        for (String uri : List.of("/api/sc/buyer/demands", "/api/sc/supplier/orders", "/api/sc/wms/stock", "/api/sc/admin/suppliers")) {
            assertEquals(200, call("ADMIN", "GET", uri), uri);
        }
    }

    @Test
    void unlistedPathsAndPreflightPass() throws Exception {
        assertEquals(200, call("SUPPLIER", "GET", "/api/chat/conversations"));
        assertEquals(200, call("SUPPLIER", "OPTIONS", "/api/sc/buyer/demands"));
    }

    @Test
    void notLoggedInLeftToSecurityFilter() throws Exception {
        assertEquals(200, call(null, "GET", "/api/sc/buyer/demands"));
    }
}
