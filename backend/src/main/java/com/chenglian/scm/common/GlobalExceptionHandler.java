package com.chenglian.scm.common;

import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BizException.class)
    public Result<Void> biz(BizException e) {
        return Result.fail(e.getCode(), e.getMessage());
    }

    @ExceptionHandler(BadCredentialsException.class)
    public Result<Void> badCredentials(BadCredentialsException e) {
        return Result.fail(401, "账号或密码错误");
    }

    @ExceptionHandler(AccessDeniedException.class)
    public Result<Void> denied(AccessDeniedException e) {
        String m = e.getMessage();
        return Result.fail(403, m == null || m.isBlank() || "Access Denied".equals(m) ? "没有权限执行此操作" : m);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public Result<Void> illegalArg(IllegalArgumentException e) {
        return Result.fail(400, e.getMessage() == null ? "参数错误" : e.getMessage());
    }

    @ExceptionHandler(DuplicateKeyException.class)
    public Result<Void> duplicate(DuplicateKeyException e) {
        return Result.fail(409, "编码或名称已存在，请检查后重试");
    }

    @ExceptionHandler(BindException.class)
    public Result<Void> bind(BindException e) {
        String msg = e.getBindingResult().getFieldError() == null
                ? "参数错误" : e.getBindingResult().getFieldError().getDefaultMessage();
        return Result.fail(400, msg);
    }

    @ExceptionHandler(Exception.class)
    public Result<Void> other(Exception e) {
        log.error("未处理的异常", e);
        return Result.fail(500, "系统开小差了，请稍后重试");
    }
}
