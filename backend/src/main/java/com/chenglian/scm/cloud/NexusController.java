package com.chenglian.scm.cloud;

import com.chenglian.scm.chat.ChatGroups;
import com.chenglian.scm.chat.SessionUser;
import com.chenglian.scm.common.Result;
import com.chenglian.scm.security.CurrentUser;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.*;

/** Nexus 在线办公：复用 /api/cloud 的目录/上传/下载，这里是编辑保存、回收站、打包、发邮件。 */
@RestController
@RequestMapping("/api/cloud/nexus")
public class NexusController {

    private final NexusService nexus;
    private final ChatGroups groups;

    public NexusController(NexusService nexus, ChatGroups groups) {
        this.nexus = nexus;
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

    @GetMapping("/files/{id}")
    public Result<Map<String, Object>> meta(@PathVariable long id) { return Result.ok(nexus.meta(me(), id)); }

    @PostMapping(value = "/files/{id}/save", consumes = "multipart/form-data")
    public Result<Map<String, Object>> save(@PathVariable long id, @RequestParam("file") MultipartFile file) throws IOException {
        return Result.ok(nexus.saveContent(me(), id, file.getBytes()));
    }

    @PostMapping("/trash")
    public Result<Map<String, Object>> trash(@RequestBody Map<String, Object> b) { return Result.ok(nexus.trash(me(), longs(b.get("fileIds")), longs(b.get("folderIds")))); }

    @GetMapping("/trash")
    public Result<Map<String, Object>> trashList() { return Result.ok(nexus.trashList(me())); }

    @PostMapping("/trash/restore")
    public Result<Map<String, Object>> restore(@RequestBody Map<String, Object> b) { return Result.ok(nexus.restore(me(), longs(b.get("ids")))); }

    @PostMapping("/trash/purge")
    public Result<Map<String, Object>> purge(@RequestBody Map<String, Object> b) { return Result.ok(nexus.purge(me(), longs(b.get("ids")))); }

    @PostMapping("/trash/empty")
    public Result<Map<String, Object>> empty() { return Result.ok(nexus.emptyTrash(me())); }

    @PostMapping("/pack")
    public Result<Map<String, Object>> pack(@RequestBody Map<String, Object> b) throws IOException {
        return Result.ok(nexus.pack(me(), longs(b.get("fileIds")), longs(b.get("folderIds")), String.valueOf(b.getOrDefault("name", "")), optLong(b.get("folderId"))));
    }

    @PostMapping("/to-mail")
    public Result<Map<String, Object>> toMail(@RequestBody Map<String, Object> b) { return Result.ok(nexus.toMail(me(), longs(b.get("fileIds")))); }
}
