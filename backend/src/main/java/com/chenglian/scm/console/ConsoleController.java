package com.chenglian.scm.console;

import com.chenglian.scm.common.Result;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 命令提示框接口（登录前可访问，靠管理员身份核验 + 临时令牌保护）。 */
@RestController
@RequestMapping("/api/console")
public class ConsoleController {

    private final ConsoleService console;

    public ConsoleController(ConsoleService console) {
        this.console = console;
    }

    private static String str(Object o) { return o == null ? "" : String.valueOf(o); }

    @PostMapping("/verify")
    public Result<Map<String, Object>> verify(@RequestBody Map<String, Object> b, HttpServletRequest req) {
        String ip = com.chenglian.scm.security.ClientIp.of(req);
        return Result.ok(console.verify(str(b.get("name")), str(b.get("idCard")), str(b.get("empNo")), str(b.get("phone")), ip));
    }

    @PostMapping("/exec")
    public Result<Map<String, Object>> exec(@RequestBody Map<String, Object> b) {
        return Result.ok(console.exec(str(b.get("token")), str(b.get("command")), Boolean.TRUE.equals(b.get("confirm"))));
    }
}
