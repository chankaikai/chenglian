package com.chenglian.scm.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.*;

/** 真实 IP 获取：只在直接连接方是内网（nginx）时才信任转发头，防止伪造 */
class ClientIpTest {

    private static MockHttpServletRequest req(String remote, String realIp, String xff) {
        MockHttpServletRequest r = new MockHttpServletRequest();
        r.setRemoteAddr(remote);
        if (realIp != null) r.addHeader("X-Real-IP", realIp);
        if (xff != null) r.addHeader("X-Forwarded-For", xff);
        return r;
    }

    @Test
    void trustsForwardedHeaderFromNginx() {
        assertEquals("203.0.113.9", ClientIp.of(req("172.18.0.5", "203.0.113.9", null)));
        assertEquals("203.0.113.9", ClientIp.of(req("10.0.0.2", null, "203.0.113.9, 172.18.0.5")));
    }

    @Test
    void ignoresForgedHeaderFromPublicClient() {
        assertEquals("198.51.100.7", ClientIp.of(req("198.51.100.7", "1.2.3.4", "5.6.7.8")));
    }

    @Test
    void ignoresMalformedHeader() {
        assertEquals("172.18.0.5", ClientIp.of(req("172.18.0.5", "<script>", null)));
    }

    @Test
    void privateAddressDetection() {
        assertTrue(ClientIp.isPrivate("127.0.0.1"));
        assertTrue(ClientIp.isPrivate("192.168.1.10"));
        assertTrue(ClientIp.isPrivate("172.17.0.3"));
        assertTrue(ClientIp.isPrivate("fd00::1"));
        assertFalse(ClientIp.isPrivate("8.8.8.8"));
        assertFalse(ClientIp.isPrivate("203.0.113.9"));
    }
}
