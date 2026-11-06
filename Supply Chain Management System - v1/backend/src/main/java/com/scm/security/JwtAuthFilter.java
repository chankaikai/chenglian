package com.scm.security;

import com.scm.service.ScmService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class JwtAuthFilter extends OncePerRequestFilter {
  private final ScmService service;
  private final byte[] key;
  public JwtAuthFilter(ScmService service, @Value("${scm.jwt-secret}") String secret) throws Exception {
    this.service = service;
    this.key = MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.UTF_8));
  }
  @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
    String header = request.getHeader("Authorization");
    if (header != null && header.startsWith("Bearer ")) {
      try {
        io.jsonwebtoken.Claims claims = Jwts.parser().verifyWith(Keys.hmacShaKeyFor(key)).build().parseSignedClaims(header.substring(7)).getPayload();
        long id = Long.parseLong(claims.getSubject());
        Number tv = claims.get("tv", Number.class);
        ScmService.AuthInfo info = service.authInfo(id);
        SessionUser user = info == null ? null : info.user();
        if (user != null && (tv == null ? 0 : tv.intValue()) == info.tv()) {
          String sid = claims.get("sid", String.class), current = info.sid();
          if (current != null && !current.equals(sid)) {
            SecurityContextHolder.clearContext();
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json;charset=UTF-8");
            new com.fasterxml.jackson.databind.ObjectMapper().writeValue(response.getOutputStream(), Map.of("code","SESSION_REPLACED","message","您的账号已在其他地方登录，当前登录已失效。如果不是您本人操作，请尽快修改密码。","fieldErrors",Map.of()));
            return;
          }
          SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user, null, java.util.List.of(new SimpleGrantedAuthority("ROLE_" + user.role()))));
          String path = request.getRequestURI();
          if (user.mustChangePassword() && !path.endsWith("/auth/me") && !path.endsWith("/auth/change-password")) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/json;charset=UTF-8");
            new com.fasterxml.jackson.databind.ObjectMapper().writeValue(response.getOutputStream(), Map.of("code","PASSWORD_CHANGE_REQUIRED","message","首次登录请先修改密码","fieldErrors",Map.of()));
            return;
          }
        }
      } catch (Exception ignored) { SecurityContextHolder.clearContext(); }
    }
    chain.doFilter(request, response);
  }
}
