package com.chenglian.scm.security;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;

import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtUtil jwtUtil;
    private final SessionGuard sessionGuard;
    private final OnlineTracker onlineTracker;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
            .cors(Customizer.withDefaults())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                .requestMatchers("/api/auth/login", "/api/auth/2fa/verify", "/api/auth/2fa/skip", "/api/auth/refresh", "/api/auth/refresh/revoke", "/api/auth/demo-accounts", "/api/auth/brand", "/api/health", "/api/console/**", "/api/auth/left/**").permitAll()
                .anyRequest().authenticated())
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req, resp, ex) -> {
                    resp.setStatus(401);
                    resp.setContentType("application/json;charset=UTF-8");
                    resp.getWriter().write("{\"code\":401,\"message\":\"登录已过期，请重新登录\"}");
                })
                .accessDeniedHandler((req, resp, ex) -> {
                    resp.setStatus(403);
                    resp.setContentType("application/json;charset=UTF-8");
                    resp.getWriter().write("{\"code\":403,\"message\":\"没有权限执行此操作\"}");
                }))
            .addFilterBefore(new JwtAuthFilter(jwtUtil, sessionGuard, onlineTracker), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @org.springframework.beans.factory.annotation.Value("${scm.cors-origins:}")
    private String corsOrigins;

    /**
     * 跨域规则：来源的主机名与请求的主机名相同（只是端口/协议不同）视为自己人——经 nginx 反代、
     * HTTPS 访问、Vite 开发代理时浏览器带的 Origin 与后端看到的 Host 端口/协议常常对不上，
     * 不放行会被 Spring 直接拒绝成 403。其余来源只放行 CORS_ORIGINS 里列出的（默认没有）。
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        List<String> extra = java.util.Arrays.stream(corsOrigins.split(",")).map(String::trim).filter(x -> !x.isEmpty()).toList();
        return request -> {
            CorsConfiguration c = new CorsConfiguration();
            String origin = request.getHeader("Origin");
            if (origin != null && sameHost(origin, request)) c.setAllowedOrigins(List.of(origin));
            else if (!extra.isEmpty()) c.setAllowedOriginPatterns(extra);
            c.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
            c.setAllowedHeaders(List.of("*"));
            return c;
        };
    }

    static boolean sameHost(String origin, jakarta.servlet.http.HttpServletRequest request) {
        try {
            String oh = java.net.URI.create(origin).getHost();
            String fwd = request.getHeader("X-Forwarded-Host");
            String host = fwd != null && !fwd.isBlank() ? fwd.split(",")[0].trim() : request.getHeader("Host");
            if (oh == null || host == null) return false;
            int i = host.startsWith("[") ? host.indexOf(']') + 1 : host.lastIndexOf(':');
            String h = i > 0 && i < host.length() && host.charAt(i) == ':' ? host.substring(0, i) : host;
            return oh.equalsIgnoreCase(h);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
