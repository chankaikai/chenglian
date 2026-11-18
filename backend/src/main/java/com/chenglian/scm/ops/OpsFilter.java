package com.chenglian.scm.ops;

import com.chenglian.scm.security.ClientIp;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** 最外层过滤器：IP 白名单拦截 + 接口调用统计 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class OpsFilter extends OncePerRequestFilter {

    private final IpRules ipRules;
    private final ApiMetrics metrics;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest r) {
        return !r.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse resp, FilterChain chain) throws ServletException, IOException {
        if (ipRules.enforced() && !ipRules.allowed(ClientIp.of(req))) {
            resp.setStatus(403);
            resp.setContentType("application/json;charset=UTF-8");
            resp.getWriter().write("{\"code\":403,\"message\":\"当前 IP 不在访问白名单内\"}");
            return;
        }
        long t = System.currentTimeMillis();
        try {
            chain.doFilter(req, resp);
        } finally {
            metrics.record(req.getMethod(), req.getRequestURI(), resp.getStatus(), System.currentTimeMillis() - t);
        }
    }
}
