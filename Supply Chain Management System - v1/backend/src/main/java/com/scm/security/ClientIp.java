package com.scm.security;

import jakarta.servlet.http.HttpServletRequest;
import java.util.regex.Pattern;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 解析当前请求的客户端地址，用于写入审计日志。
 * 部署时请求先经过 Nginx，Nginx 会用 $remote_addr 覆盖 X-Real-IP，
 * 因此优先取 X-Real-IP，没有时才回退到连接地址。
 * 注意：若后端端口被直接暴露，客户端可以伪造该请求头，生产环境应只对内网开放后端端口。
 */
public final class ClientIp {
  private static final Pattern VALID = Pattern.compile("^[0-9a-fA-F:.]{3,45}$");
  private ClientIp() {}

  public static String resolve() {
    if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs)) return "-";
    HttpServletRequest request = attrs.getRequest();
    String ip = request.getHeader("X-Real-IP");
    if (ip == null || !VALID.matcher(ip.trim()).matches()) ip = request.getRemoteAddr();
    return ip != null && VALID.matcher(ip.trim()).matches() ? ip.trim() : "-";
  }
}
