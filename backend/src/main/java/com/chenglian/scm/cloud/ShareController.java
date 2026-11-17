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

/** 云上云分享链接接口。访问者接口同样要求登录。 */
@RestController
@RequestMapping("/api/cloud/share")
public class ShareController {

    private final ShareService share;
    private final ChatGroups groups;

    public ShareController(ShareService share, ChatGroups groups) { this.share = share; this.groups = groups; }

    private SessionUser me() {
        var u = CurrentUser.get();
        return new SessionUser(u.getUserId(), u.getUsername(), u.getRealName(), ChatGroups.tierCode(groups.tier(u.getUserId())), false);
    }

    @PostMapping
    public Result<Map<String, Object>> create(@RequestBody Map<String, Object> b) {
        int days = b.get("days") == null ? 7 : ((Number) b.get("days")).intValue();
        return Result.ok(share.create(me(), (String) b.get("kind"), ((Number) b.get("targetId")).longValue(), days, (String) b.get("pwd")));
    }

    @GetMapping("/mine")
    public Result<Map<String, Object>> mine() { return Result.ok(Map.of("items", share.mine(me()))); }

    @DeleteMapping("/{id}")
    public Result<Void> cancel(@PathVariable long id) { share.cancel(me(), id); return Result.ok(); }

    /** 先探测：是否需要提取码 */
    @GetMapping("/s/{token}/brief")
    public Result<Map<String, Object>> brief(@PathVariable String token) { return Result.ok(share.brief(token)); }

    @PostMapping("/s/{token}/open")
    public Result<Map<String, Object>> open(@PathVariable String token, @RequestBody(required = false) Map<String, Object> b) {
        b = b == null ? Map.of() : b;
        Long folder = b.get("folderId") == null ? null : ((Number) b.get("folderId")).longValue();
        try { return Result.ok(share.info(token, (String) b.get("pwd"), folder)); }
        catch (ShareService.NeedPwd e) { throw new IllegalArgumentException(e.getMessage()); }
    }

    @GetMapping("/s/{token}/files/{id}")
    public ResponseEntity<byte[]> download(@PathVariable String token, @PathVariable long id, @RequestParam(required = false) String pwd) throws IOException {
        ChatService.Download d;
        try { d = share.download(token, pwd, id); } catch (ShareService.NeedPwd e) { throw new IllegalArgumentException(e.getMessage()); }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(d.name(), StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.APPLICATION_OCTET_STREAM).body(d.data());
    }

    @PostMapping("/s/{token}/save")
    @SuppressWarnings("unchecked")
    public Result<Map<String, Object>> save(@PathVariable String token, @RequestBody Map<String, Object> b) {
        List<Long> ids = new ArrayList<>();
        if (b.get("fileIds") instanceof List<?> l) for (Object o : l) ids.add(((Number) o).longValue());
        Long folder = b.get("folderId") == null ? null : ((Number) b.get("folderId")).longValue();
        try { return Result.ok(share.save(me(), token, (String) b.get("pwd"), ids, folder)); }
        catch (ShareService.NeedPwd e) { throw new IllegalArgumentException(e.getMessage()); }
    }
}
