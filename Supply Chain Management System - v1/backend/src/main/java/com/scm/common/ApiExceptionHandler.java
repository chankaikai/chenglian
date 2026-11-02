package com.scm.common;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {
  @ExceptionHandler(IllegalArgumentException.class) ResponseEntity<?> badRequest(IllegalArgumentException e) { return ResponseEntity.badRequest().body(error("BAD_REQUEST",e.getMessage())); }
  @ExceptionHandler(AccessDeniedException.class) ResponseEntity<?> forbidden(AccessDeniedException e) { return ResponseEntity.status(HttpStatus.FORBIDDEN).body(error("FORBIDDEN","当前角色无权执行此操作")); }
  @ExceptionHandler(Exception.class) ResponseEntity<?> failure(Exception e) { return ResponseEntity.internalServerError().body(error("INTERNAL_ERROR",e.getMessage()==null?"系统内部错误":e.getMessage())); }
  private Map<String,Object> error(String code,String message){return Map.of("code",code,"message",message,"fieldErrors",Map.of(),"traceId",java.util.UUID.randomUUID().toString());}
}
