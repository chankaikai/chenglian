package com.chenglian.scm.common;

import lombok.extern.slf4j.Slf4j;

import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.DataIntegrityViolationException;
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

    private static final Map<String, String> COL = Map.ofEntries(
            Map.entry("remark", "备注"), Map.entry("reason", "原因"), Map.entry("address", "地址"), Map.entry("name", "名称"), Map.entry("code", "编码"),
            Map.entry("spec", "规格"), Map.entry("phone", "手机号"), Map.entry("email", "邮箱"), Map.entry("title", "标题"), Map.entry("content", "内容"),
            Map.entry("note", "说明"), Map.entry("batch_no", "批次号"), Map.entry("tracking_no", "运单号"), Map.entry("invoice_no", "发票号"),
            Map.entry("qty", "数量"), Map.entry("price", "单价"), Map.entry("amount", "金额"));

    /** 超长、数值越界、必填为空：把数据库的英文报错翻成能看懂的提示 */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public Result<Void> integrity(DataIntegrityViolationException e) {
        String m = String.valueOf(e.getMostSpecificCause().getMessage());
        java.util.regex.Matcher c = java.util.regex.Pattern.compile("column '([^']+)'").matcher(m);
        String col = c.find() ? c.group(1) : null;
        String label = col == null ? "某个字段" : "「" + COL.getOrDefault(col, col) + "」";
        if (m.contains("Data too long")) return Result.fail(400, label + "内容太长，请精简后再提交");
        if (m.contains("Out of range")) return Result.fail(400, label + "的数值超出允许范围，请检查是否多输了几位");
        if (m.contains("cannot be null") || m.contains("doesn't have a default")) return Result.fail(400, label + "不能为空");
        if (m.contains("Incorrect") && m.contains("value")) return Result.fail(400, label + "的格式不正确（例如含有不支持的特殊字符）");
        log.warn("数据完整性错误：{}", m);
        return Result.fail(400, "提交的数据不符合要求，请检查后重试");
    }

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public Result<Void> unreadable(Exception e) {
        return Result.fail(400, "提交的内容格式不正确，请刷新页面后重试");
    }

    @ExceptionHandler({org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class, org.springframework.web.bind.MissingServletRequestParameterException.class})
    public Result<Void> badParam(Exception e) {
        return Result.fail(400, "请求参数不正确，请刷新页面后重试");
    }

    @ExceptionHandler({org.springframework.dao.CannotAcquireLockException.class, org.springframework.dao.ConcurrencyFailureException.class})
    public Result<Void> conflict(Exception e) {
        return Result.fail(409, "同一时间有其他人在操作这条数据，请稍后再试");
    }

    @ExceptionHandler(Exception.class)
    public Result<Void> other(Exception e) {
        log.error("未处理的异常", e);
        return Result.fail(500, "服务器处理出错，已记录。请稍后重试，反复出现请联系管理员");
    }
}
