package com.chenglian.scm.migration;

import com.chenglian.scm.common.Result;
import com.chenglian.scm.security.CurrentUser;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/** 数据迁移中心（仅系统管理员）。 */
@RestController
@RequestMapping("/api/migration")
public class MigrationController {

    private final MigrationService svc;

    public MigrationController(MigrationService svc) { this.svc = svc; }

    private void admin() { if (!CurrentUser.has("ADMIN")) throw new AccessDeniedException("只有系统管理员可以使用数据迁移中心"); }

    @GetMapping("/info")
    public Result<Map<String, Object>> info() { admin(); return Result.ok(svc.info()); }

    @GetMapping("/export")
    public ResponseEntity<StreamingResponseBody> export(@RequestParam(defaultValue = "true") boolean files) {
        admin();
        String by = CurrentUser.get().getUsername();
        String name = "chenglian-migration-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + (files ? "" : "-data-only") + ".zip";
        StreamingResponseBody body = os -> svc.export(os, files, by);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name, StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.APPLICATION_OCTET_STREAM).body(body);
    }

    /** 上传后先读取清单，供前端展示确认信息（不改动数据）。 */
    @PostMapping("/inspect")
    public Result<Map<String, Object>> inspect(@RequestParam("file") MultipartFile file) throws IOException {
        admin();
        Path tmp = Files.createTempFile("scm-migrate-", ".zip");
        try { file.transferTo(tmp); return Result.ok(svc.inspect(tmp)); }
        catch (java.util.zip.ZipException e) { throw new IllegalArgumentException("文件不是有效的 zip 迁移包"); }
        finally { Files.deleteIfExists(tmp); }
    }

    @PostMapping("/import")
    public Result<Map<String, Object>> restore(@RequestParam("file") MultipartFile file, @RequestParam String confirm) throws IOException {
        admin();
        if (!"确认覆盖".equals(confirm)) throw new IllegalArgumentException("请输入「确认覆盖」后再导入");
        Path tmp = Files.createTempFile("scm-migrate-", ".zip");
        try { file.transferTo(tmp); return Result.ok(svc.restore(tmp)); }
        catch (java.util.zip.ZipException e) { throw new IllegalArgumentException("文件不是有效的 zip 迁移包"); }
        finally { Files.deleteIfExists(tmp); }
    }
}
