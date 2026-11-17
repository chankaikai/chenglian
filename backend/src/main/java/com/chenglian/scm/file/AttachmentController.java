package com.chenglian.scm.file;

import com.chenglian.scm.common.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/files")
@RequiredArgsConstructor
public class AttachmentController {

    private final AttachmentService service;

    @GetMapping
    public Result<List<Attachment>> list(@RequestParam String type, @RequestParam Long id) {
        return Result.ok(service.list(type, id));
    }

    @PostMapping("/upload")
    public Result<Attachment> upload(@RequestParam String type, @RequestParam Long id, @RequestParam("file") MultipartFile file) {
        return Result.ok(service.upload(type, id, file));
    }

    @GetMapping("/{attId}/download")
    public ResponseEntity<FileSystemResource> download(@PathVariable Long attId) {
        Attachment a = service.get(attId);
        String ct = a.getStoredName().endsWith(".pdf") ? "application/pdf"
                : a.getStoredName().endsWith(".png") ? "image/png" : a.getStoredName().endsWith(".webp") ? "image/webp" : "image/jpeg";
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(ct))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(a.getFileName(), StandardCharsets.UTF_8).build().toString())
                .body(new FileSystemResource(service.path(a)));
    }

    @DeleteMapping("/{attId}")
    public Result<Void> delete(@PathVariable Long attId) {
        service.delete(attId);
        return Result.ok();
    }
}
