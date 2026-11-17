package com.chenglian.scm.system.controller;

import com.chenglian.scm.common.BizException;
import com.chenglian.scm.common.Result;
import com.chenglian.scm.security.CurrentUser;
import com.chenglian.scm.security.OnlineTracker;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/system/online")
@RequiredArgsConstructor
public class OnlineController {

    private final OnlineTracker tracker;
    private final JdbcTemplate jdbc;
    private final com.chenglian.scm.security.SessionGuard guard;

    /** 当前在线的用户（2 分钟内有过请求） */
    @GetMapping
    public Result<List<Map<String, Object>>> list() {
        CurrentUser.require("ADMIN");
        return Result.ok(tracker.online());
    }

    /** 强制下线：会话版本号 +1，对方现有的登录凭证立刻失效（沿用单点登录机制），仅管理员可用 */
    @PostMapping("/{userId}/kick")
    public Result<Void> kick(@PathVariable Long userId) {
        CurrentUser.require("ADMIN");
        if (userId.equals(CurrentUser.get().getUserId())) throw new BizException("不能把自己踢下线");
        jdbc.update("UPDATE sys_user SET session_ver=session_ver+1 WHERE id=?", userId);
        guard.invalidate(userId);
        tracker.remove(userId);
        return Result.ok();
    }
}
