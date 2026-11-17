package com.chenglian.scm.console;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** 命令提示框 stop-cloudservice / stop-chatservice 生效的地方：关闭后对应接口一律返回 503 与提示。 */
@Component
public class ServiceGateFilter extends OncePerRequestFilter {

    private final ServiceFlags flags;

    public ServiceGateFilter(ServiceFlags flags) {
        this.flags = flags;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse resp, FilterChain chain) throws ServletException, IOException {
        String uri = req.getRequestURI();
        String msg = null;
        if (uri.startsWith("/api/cloud") && !flags.on(ServiceFlags.CLOUD)) msg = "云上云服务已被管理员暂停，请稍后再试";
        else if (uri.startsWith("/api/chat") && !flags.on(ServiceFlags.CHAT)) msg = "群组空间聊天服务已被管理员暂停，请稍后再试";
        if (msg == null) {
            chain.doFilter(req, resp);
            return;
        }
        resp.setStatus(503);
        resp.setContentType("application/json;charset=UTF-8");
        resp.getWriter().write("{\"code\":503,\"message\":\"" + msg + "\"}");
    }
}
