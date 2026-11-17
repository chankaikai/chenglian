package com.chenglian.scm.config;

import com.chenglian.scm.common.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/events")
public class EventController {

    private final ChangeHub hub;

    public EventController(ChangeHub hub) { this.hub = hub; }

    /** 长轮询：since 不传表示只取当前版本号；传了则最多等 25 秒，有变更立即返回。 */
    @GetMapping("/poll")
    public Result<Map<String, Object>> poll(@RequestParam(required = false) Long since) throws InterruptedException {
        long v = since == null ? hub.current() : hub.await(since, 25_000);
        return Result.ok(Map.of("version", v, "biz", hub.business()));
    }
}
