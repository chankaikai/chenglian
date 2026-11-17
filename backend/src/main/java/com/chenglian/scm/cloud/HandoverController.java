package com.chenglian.scm.cloud;

import com.chenglian.scm.chat.ChatGroups;
import com.chenglian.scm.chat.ChatService;
import com.chenglian.scm.chat.SessionUser;
import com.chenglian.scm.common.Result;
import com.chenglian.scm.security.CurrentUser;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** 离职交接与部门文件接口。 */
@RestController
@RequestMapping("/api/cloud")
public class HandoverController {

    private final HandoverService svc;
    private final ChatGroups groups;

    public HandoverController(HandoverService svc, ChatGroups groups) {
        this.svc = svc;
        this.groups = groups;
    }

    private SessionUser me() {
        var u = CurrentUser.get();
        return new SessionUser(u.getUserId(), u.getUsername(), u.getRealName(), ChatGroups.tierCode(groups.tier(u.getUserId())), false);
    }

    private static Long optLong(Object o) { return o == null || String.valueOf(o).isBlank() ? null : Long.valueOf(String.valueOf(o)); }

    private static List<Long> longs(Object o) {
        List<Long> r = new ArrayList<>();
        if (o instanceof Collection<?> c) for (Object x : c) if (x != null) r.add(((Number) x).longValue());
        return r;
    }

    @GetMapping("/handover")
    public Result<Map<String, Object>> pending() { return Result.ok(svc.pending(me())); }

    @GetMapping("/handover/{userId}/list")
    public Result<Map<String, Object>> browse(@PathVariable long userId, @RequestParam(required = false) Long folderId) { return Result.ok(svc.browseDeparted(me(), userId, folderId)); }

    @PostMapping("/handover/{userId}/transfer")
    public Result<Map<String, Object>> transfer(@PathVariable long userId, @RequestBody Map<String, Object> b) {
        return Result.ok(svc.transfer(me(), userId, longs(b.get("fileIds")), longs(b.get("folderIds")), String.valueOf(b.get("target")), optLong(b.get("folderId"))));
    }

    @DeleteMapping("/handover/{userId}/space")
    public Result<Map<String, Object>> release(@PathVariable long userId) { return Result.ok(svc.release(me(), userId)); }

    @GetMapping("/supervised")
    public Result<Map<String, Object>> supervised() { return Result.ok(Map.of("items", svc.supervised(me()))); }

    @GetMapping("/supervised/{userId}/list")
    public Result<Map<String, Object>> browseSupervised(@PathVariable long userId, @RequestParam(required = false) Long folderId) { return Result.ok(svc.browseSupervised(me(), userId, folderId)); }

    @GetMapping("/dept/list")
    public Result<Map<String, Object>> deptList(@RequestParam(required = false) Long folderId) { return Result.ok(svc.deptFiles(me(), folderId)); }

    @PostMapping("/dept/delete")
    public Result<Map<String, Object>> deptDelete(@RequestBody Map<String, Object> b) { return Result.ok(svc.deptDelete(me(), longs(b.get("fileIds")), longs(b.get("folderIds")))); }

    @GetMapping("/shared/files/{id}/content")
    public ResponseEntity<byte[]> content(@PathVariable long id) throws IOException {
        ChatService.Download d = svc.content(me(), id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(d.name(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.APPLICATION_OCTET_STREAM).body(d.data());
    }
}
