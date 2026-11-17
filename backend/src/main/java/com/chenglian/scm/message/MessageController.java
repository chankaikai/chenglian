package com.chenglian.scm.message;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.chenglian.scm.common.Result;
import com.chenglian.scm.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/messages")
@RequiredArgsConstructor
public class MessageController {

    private final MessageService service;

    @GetMapping
    public Result<Page<SysMessage>> page(@RequestParam(defaultValue = "1") long current, @RequestParam(defaultValue = "10") long size,
                                         @RequestParam(defaultValue = "false") boolean unreadOnly) {
        return Result.ok(service.page(CurrentUser.get().getUsername(), current, size, unreadOnly));
    }

    @GetMapping("/unread-count")
    public Result<Map<String, Long>> unread() {
        return Result.ok(Map.of("count", service.unread(CurrentUser.get().getUsername())));
    }

    @PostMapping("/{id}/read")
    public Result<Void> read(@PathVariable Long id) {
        service.read(CurrentUser.get().getUsername(), id);
        return Result.ok();
    }

    @PostMapping("/read-all")
    public Result<Void> readAll() {
        service.readAll(CurrentUser.get().getUsername());
        return Result.ok();
    }

    @DeleteMapping("/read")
    public Result<Void> clearRead() {
        service.clearRead(CurrentUser.get().getUsername());
        return Result.ok();
    }
}
