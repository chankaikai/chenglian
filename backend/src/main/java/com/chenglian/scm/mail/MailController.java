package com.chenglian.scm.mail;

import com.chenglian.scm.common.Result;
import com.chenglian.scm.security.CurrentUser;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** 站内信（邮件）接口 /api/mail/** */
@RestController
@RequestMapping("/api/mail")
public class MailController {

    private final MailService mail;

    public MailController(MailService mail) {
        this.mail = mail;
    }

    private MailService.Me me() {
        var u = CurrentUser.get();
        return new MailService.Me(u.getUserId(), u.getUsername(), u.getRealName(), CurrentUser.has("ADMIN"));
    }

    private static List<Long> longs(Object o) {
        List<Long> r = new ArrayList<>();
        if (o instanceof Collection<?> c) for (Object x : c) if (x != null) r.add(((Number) x).longValue());
        return r;
    }

    @GetMapping("/unread")
    public Result<Map<String, Object>> unread() { return Result.ok(Map.of("count", mail.unread(me()))); }

    @GetMapping("/users")
    public Result<Map<String, Object>> users(@RequestParam(required = false) String keyword) { return Result.ok(Map.of("items", mail.users(me(), keyword))); }

    @GetMapping("/depts")
    public Result<Map<String, Object>> depts() { return Result.ok(Map.of("items", mail.depts(), "admin", me().admin())); }

    @PostMapping(value = "/attachments", consumes = "multipart/form-data")
    public Result<Map<String, Object>> upload(@RequestParam("file") MultipartFile file) throws IOException { return Result.ok(mail.upload(me(), file)); }

    @GetMapping("/attachments/pending")
    public Result<Map<String, Object>> pending() { return Result.ok(Map.of("items", mail.pending(me()))); }

    @DeleteMapping("/attachments/{id}")
    public Result<Void> removeAttachment(@PathVariable long id) { mail.removePending(me(), id); return Result.ok(); }

    @PostMapping("/send")
    public Result<Map<String, Object>> send(@RequestBody Map<String, Object> b) {
        return Result.ok(mail.send(me(), (String) b.get("scope"), longs(b.get("userIds")), longs(b.get("deptIds")), (String) b.get("subject"), (String) b.get("body"), longs(b.get("attachmentIds"))));
    }

    @GetMapping("/list")
    public Result<Map<String, Object>> list(@RequestParam(defaultValue = "inbox") String box, @RequestParam(required = false) String keyword,
                                            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "30") int size) {
        return Result.ok(mail.list(me(), box, keyword, page, size));
    }

    @GetMapping("/threads/{id}")
    public Result<Map<String, Object>> thread(@PathVariable long id) { return Result.ok(mail.thread(me(), id)); }

    @PostMapping("/threads/{id}/reply")
    public Result<Map<String, Object>> reply(@PathVariable long id, @RequestBody Map<String, Object> b) { return Result.ok(mail.reply(me(), id, (String) b.get("body"), longs(b.get("attachmentIds")))); }

    @PostMapping("/threads/{id}/star")
    public Result<Void> star(@PathVariable long id, @RequestBody Map<String, Object> b) { mail.star(me(), id, Boolean.TRUE.equals(b.get("on"))); return Result.ok(); }

    @PostMapping("/delete")
    public Result<Void> delete(@RequestBody Map<String, Object> b) { mail.delete(me(), longs(b.get("ids"))); return Result.ok(); }

    @DeleteMapping("/batches/{batchId}")
    public Result<Void> deleteBatch(@PathVariable String batchId) { mail.deleteBatch(me(), batchId); return Result.ok(); }

    @GetMapping("/batches/{batchId}")
    public Result<Map<String, Object>> batch(@PathVariable String batchId) { return Result.ok(mail.batch(me(), batchId)); }

    @GetMapping("/attachments/{id}/content")
    public ResponseEntity<byte[]> attachment(@PathVariable long id) throws IOException {
        MailService.File f = mail.attachment(me(), id);
        ContentDisposition cd = (f.inline() ? ContentDisposition.inline() : ContentDisposition.attachment()).filename(f.name(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, cd.toString()).header("X-Content-Type-Options", "nosniff")
                .contentType(f.inline() ? MediaType.parseMediaType(f.mime()) : MediaType.APPLICATION_OCTET_STREAM).body(f.data());
    }
}
