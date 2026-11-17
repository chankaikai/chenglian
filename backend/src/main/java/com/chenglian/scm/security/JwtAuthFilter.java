package com.chenglian.scm.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** 注意：不能声明为 @Component，否则会被 Spring Boot 额外注册为 Servlet 过滤器，导致认证信息被覆盖 */
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final SessionGuard guard;
    private final OnlineTracker tracker;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            LoginUser user = jwtUtil.parse(header.substring(7));
            if (user != null) {
                SessionGuard.Verdict v = guard.check(user, jwtUtil.sessionVer(header.substring(7)), request.getRequestURI());
                if (v != null) {
                    response.setStatus(v.status());
                    response.setContentType("application/json;charset=UTF-8");
                    response.getWriter().write("{\"code\":" + v.status() + ",\"message\":\"" + v.message() + "\"}");
                    return;
                }
                var authorities = user.getRoles().stream()
                        .map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList();
                tracker.touch(user, ClientIp.of(request), request.getRequestURI());
                SecurityContextHolder.getContext()
                        .setAuthentication(new UsernamePasswordAuthenticationToken(user, null, authorities));
            }
        }
        chain.doFilter(request, response);
    }
}
