package com.chenglian.scm.cloud;

import com.chenglian.scm.chat.ChatGroups;
import com.chenglian.scm.chat.SessionUser;
import com.chenglian.scm.common.Result;
import com.chenglian.scm.security.CurrentUser;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/** Nexus 共享协同编辑接口 /api/cloud/nexus/share/** */
@RestController
@RequestMapping("/api/cloud/nexus/share")
public class CollabController {

    private final CollabService collab;
    private final ChatGroups groups;

    public CollabController(CollabService collab, ChatGroups groups) {
        this.collab = collab;
        this.groups = groups;
    }

    private SessionUser me() {
        var u = CurrentUser.get();
        return new SessionUser(u.getUserId(), u.getUsername(), u.getRealName(), ChatGroups.tierCode(groups.tier(u.getUserId())), false);
    }

    @PostMapping("/files/{fileId}")
    public Result<Map<String, Object>> create(@PathVariable long fileId, @RequestBody Map<String, Object> b) {
        return Result.ok(collab.create(me(), fileId, (String) b.get("mode"), (String) b.get("data")));
    }

    @GetMapping("/files/{fileId}")
    public Result<Map<String, Object>> byFile(@PathVariable long fileId) { return Result.ok(collab.byFile(me(), fileId)); }

    @DeleteMapping("/files/{fileId}")
    public Result<Map<String, Object>> cancel(@PathVariable long fileId) { return Result.ok(collab.cancel(me(), fileId)); }

    @GetMapping("/{token}")
    public Result<Map<String, Object>> open(@PathVariable String token) { return Result.ok(collab.open(me(), token)); }

    @GetMapping("/{token}/changes")
    public Result<Map<String, Object>> changes(@PathVariable String token, @RequestParam long since) { return Result.ok(collab.changes(token, since)); }

    @PostMapping("/{token}/patch")
    @SuppressWarnings("unchecked")
    public Result<Map<String, Object>> patch(@PathVariable String token, @RequestBody Map<String, Object> b) {
        return Result.ok(collab.patch(me(), token, (List<Map<String, Object>>) b.get("cells")));
    }

    @PostMapping("/{token}/doc")
    public Result<Map<String, Object>> doc(@PathVariable String token, @RequestBody Map<String, Object> b) {
        return Result.ok(collab.saveDoc(me(), token, (String) b.get("content"), ((Number) b.get("baseVersion")).longValue(), Boolean.TRUE.equals(b.get("force"))));
    }
}
