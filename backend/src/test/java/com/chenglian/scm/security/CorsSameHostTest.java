package com.chenglian.scm.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.*;

/** 跨域：同主机名（端口/协议不同）放行，其他主机拒绝 */
class CorsSameHostTest {

    private static MockHttpServletRequest req(String host, String fwd) {
        MockHttpServletRequest r = new MockHttpServletRequest();
        if (host != null) r.addHeader("Host", host);
        if (fwd != null) r.addHeader("X-Forwarded-Host", fwd);
        return r;
    }

    @Test
    void sameHostnameDifferentPortOrSchemeIsAllowed() {
        assertTrue(SecurityConfig.sameHost("https://localhost", req("localhost", null)));          // nginx 反代：Host 不带端口
        assertTrue(SecurityConfig.sameHost("http://localhost:5173", req("localhost:18080", null))); // Vite 开发代理
        assertTrue(SecurityConfig.sameHost("https://scm.example.com", req("backend:8080", "scm.example.com")));
        assertTrue(SecurityConfig.sameHost("http://LOCALHOST", req("localhost", null)));
    }

    @Test
    void otherHostsAreRejected() {
        assertFalse(SecurityConfig.sameHost("http://evil.com", req("localhost", null)));
        assertFalse(SecurityConfig.sameHost("http://localhost.evil.com", req("localhost", null)));
        assertFalse(SecurityConfig.sameHost("not a url", req("localhost", null)));
        assertFalse(SecurityConfig.sameHost("http://localhost", req(null, null)));
    }
}
