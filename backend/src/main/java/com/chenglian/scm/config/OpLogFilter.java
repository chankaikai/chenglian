package com.chenglian.scm.config;

import com.chenglian.scm.security.LoginUser;
import com.chenglian.scm.system.entity.SysOpLog;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Set;

/** 记录所有写操作（新增/修改/删除），登录接口除外，便于审计追溯 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
@RequiredArgsConstructor
public class OpLogFilter extends OncePerRequestFilter {

    private static final Set<String> WRITE = Set.of("POST", "PUT", "DELETE");

    private final OpLogWriter writer;
    private final ChangeHub hub;
    private final com.chenglian.scm.security.IpGeo geo;

    /** 这些模块的写操作（聊天、邮件、在线办公、云盘、会议、站内信、个人设置等）不会改变业务单据，业务列表页不必跟着刷新 */
    private static final String[] NOISY = {"/api/chat", "/api/mail", "/api/cloud", "/api/meetings", "/api/messages", "/api/profile", "/api/settings", "/api/files", "/api/console", "/api/export"};

    static boolean isBusiness(String uri) {
        for (String p : NOISY) if (uri.startsWith(p)) return false;
        return true;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest r) {
        return !WRITE.contains(r.getMethod()) || r.getRequestURI().startsWith("/api/auth/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse resp,
                                    FilterChain chain) throws ServletException, IOException {
        long start = System.currentTimeMillis();
        try {
            chain.doFilter(req, resp);
        } finally {
            if (resp.getStatus() < 400) hub.bump(isBusiness(req.getRequestURI()));
            try {
                Authentication a = SecurityContextHolder.getContext().getAuthentication();
                SysOpLog l = new SysOpLog();
                l.setUsername(a != null && a.getPrincipal() instanceof LoginUser u ? u.getUsername() : "anonymous");
                l.setHttpMethod(req.getMethod());
                l.setUri(req.getRequestURI());
                String ip = com.chenglian.scm.security.ClientIp.of(req);
                l.setIp(ip);
                l.setIpRegion(geo.regionOf(ip));
                l.setSuccess(resp.getStatus() < 400 ? 1 : 0);
                l.setCostMs((int) (System.currentTimeMillis() - start));
                l.setCreatedAt(LocalDateTime.now());
                writer.add(l);
            } catch (Exception ignored) {
                // 日志写入失败不能影响业务
            }
        }
    }
}
