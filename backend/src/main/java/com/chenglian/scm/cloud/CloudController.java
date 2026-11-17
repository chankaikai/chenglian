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
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** 云上云接口：个人网盘（目录、上传、从聊天保存、复制/移动/删除、下载）与管理员的容量管理。 */
@RestController
@RequestMapping("/api/cloud")
public class CloudController {

    private final CloudService cloud;
    private final ChatGroups groups;

    private final org.springframework.jdbc.core.JdbcTemplate db;

    public CloudController(CloudService cloud, ChatGroups groups, org.springframework.jdbc.core.JdbcTemplate db) {
        this.cloud = cloud;
        this.groups = groups;
        this.db = db;
    }

    /** 部门空间：用「负的部门ID」当作所有者，复用个人网盘的全部逻辑。部门成员可读、上传、新建文件夹；删除/移动/重命名需要主管及以上。 */
    private SessionUser who(String space, boolean manage) {
        SessionUser u = me();
        if (!"DEPT".equals(space)) return u;
        List<Long> d = db.queryForList("SELECT dept_id FROM sys_user WHERE id=? AND dept_id IS NOT NULL", Long.class, u.id());
        if (d.isEmpty()) throw new IllegalArgumentException("你还没有所属部门，不能使用部门空间");
        if (manage && groups.tier(u.id()) < 2) throw new org.springframework.security.access.AccessDeniedException("部门空间里的删除、移动、重命名需要主管及以上职级");
        return new SessionUser(-d.get(0), u.username(), u.realName(), u.role(), false);
    }

    private SessionUser me() {
        var u = CurrentUser.get();
        return new SessionUser(u.getUserId(), u.getUsername(), u.getRealName(), ChatGroups.tierCode(groups.tier(u.getUserId())), false);
    }

    private static String str(Object o) { return o == null ? "" : String.valueOf(o); }

    private static Long optLong(Object o) { return o == null || String.valueOf(o).isBlank() ? null : Long.valueOf(String.valueOf(o)); }

    private static List<Long> longs(Object o) {
        List<Long> r = new ArrayList<>();
        if (o instanceof Collection<?> c) for (Object x : c) if (x != null) r.add(((Number) x).longValue());
        return r;
    }

    @GetMapping("/overview")
    public Result<Map<String, Object>> overview(@RequestParam(required = false) String space) {
        Map<String, Object> o = new LinkedHashMap<>(cloud.overview(who(space, false)));
        if ("DEPT".equals(space)) o.put("deptName", db.queryForObject("SELECT d.name FROM sys_user u JOIN sys_dept d ON d.id=u.dept_id WHERE u.id=?", String.class, me().id()));
        return Result.ok(o);
    }

    @GetMapping("/list")
    public Result<Map<String, Object>> list(@RequestParam(required = false) Long folderId, @RequestParam(required = false) String keyword,
                                            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "50") int size, @RequestParam(required = false) String space) {
        Map<String, Object> o = new LinkedHashMap<>(cloud.list(who(space, false), folderId, keyword, page, size));
        if ("DEPT".equals(space)) o.put("canManage", groups.tier(me().id()) >= 2);
        return Result.ok(o);
    }

    @GetMapping("/folders")
    public Result<Map<String, Object>> folders(@RequestParam(required = false) String space) { return Result.ok(Map.of("items", cloud.allFolders(who(space, false)))); }

    @PostMapping("/folders")
    public Result<Map<String, Object>> newFolder(@RequestBody Map<String, Object> b, @RequestParam(required = false) String space) { return Result.ok(cloud.createFolder(who(space, false), optLong(b.get("parentId")), str(b.get("name")))); }

    @PutMapping("/folders/{id}")
    public Result<Map<String, Object>> renameFolder(@PathVariable long id, @RequestBody Map<String, Object> b, @RequestParam(required = false) String space) { return Result.ok(cloud.renameFolder(who(space, true), id, str(b.get("name")))); }

    @PutMapping("/files/{id}")
    public Result<Map<String, Object>> renameFile(@PathVariable long id, @RequestBody Map<String, Object> b, @RequestParam(required = false) String space) { return Result.ok(cloud.renameFile(who(space, true), id, str(b.get("name")))); }

    @PostMapping(value = "/upload", consumes = "multipart/form-data")
    public Result<Map<String, Object>> upload(@RequestParam(required = false) Long folderId, @RequestParam("file") MultipartFile file, @RequestParam(required = false) String space) throws IOException {
        return Result.ok(cloud.upload(who(space, false), folderId, file));
    }

    @PostMapping("/save-from-chat")
    public Result<Map<String, Object>> saveFromChat(@RequestBody Map<String, Object> b, @RequestParam(required = false) String space) {
        if (space == null && b.get("space") != null) space = String.valueOf(b.get("space"));
        return Result.ok(cloud.saveFromChat(who(space, false), ((Number) b.get("messageId")).longValue(), optLong(b.get("folderId")), null));
    }

    @PostMapping("/move")
    public Result<Map<String, Object>> move(@RequestBody Map<String, Object> b, @RequestParam(required = false) String space) { return Result.ok(cloud.move(who(space, true), longs(b.get("fileIds")), longs(b.get("folderIds")), optLong(b.get("targetFolderId")))); }

    @PostMapping("/copy")
    public Result<Map<String, Object>> copy(@RequestBody Map<String, Object> b, @RequestParam(required = false) String space) { return Result.ok(cloud.copy(who(space, false), longs(b.get("fileIds")), optLong(b.get("targetFolderId")))); }

    @PostMapping("/delete")
    public Result<Map<String, Object>> delete(@RequestBody Map<String, Object> b, @RequestParam(required = false) String space) { return Result.ok(cloud.delete(who(space, true), longs(b.get("fileIds")), longs(b.get("folderIds")))); }

    @GetMapping("/files/{id}/content")
    public ResponseEntity<byte[]> content(@PathVariable long id, @RequestParam(required = false) String space) throws IOException {
        ChatService.Download d = cloud.content(who(space, false), id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(d.name(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.APPLICATION_OCTET_STREAM).body(d.data());
    }

    @GetMapping("/admin/users")
    public Result<Map<String, Object>> adminUsers(@RequestParam(required = false) String keyword, @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        return Result.ok(cloud.adminUsers(me(), keyword, page, size));
    }

    @PutMapping("/admin/quota")
    public Result<Map<String, Object>> setQuota(@RequestBody Map<String, Object> b) {
        return Result.ok(cloud.setQuota(me(), ((Number) b.get("userId")).longValue(), ((Number) b.get("quotaGb")).doubleValue()));
    }

    @DeleteMapping("/admin/users/{id}/space")
    public Result<Map<String, Object>> release(@PathVariable long id) { return Result.ok(cloud.releaseSpace(me(), id)); }
}
