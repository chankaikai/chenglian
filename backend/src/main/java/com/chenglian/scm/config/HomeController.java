package com.chenglian.scm.config;

import com.chenglian.scm.chat.ChatController;
import com.chenglian.scm.common.Result;
import com.chenglian.scm.mail.MailController;
import com.chenglian.scm.message.MessageController;
import com.chenglian.scm.workflow.WorkflowController;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 首页汇总：侧栏红点和工作台原来要分别发 7~10 个请求，这里一次取完。
 * 每一项的数据格式与原来的单个接口完全一致，任何一项失败（例如某岗位没有人事权限）只是该项为 null，不影响其他项。
 */
@RestController
@RequestMapping("/api/home")
@RequiredArgsConstructor
public class HomeController {

    private final WorkflowController workflow;
    private final MessageController message;
    private final ChatController chat;
    private final MailController mail;

    @GetMapping("/summary")
    public Result<Map<String, Object>> summary() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("todoCount", safe(workflow::todoCount));
        m.put("todoBreakdown", safe(workflow::todoBreakdown));
        m.put("todo", safe(workflow::todo));
        m.put("actions", safe(workflow::actions));
        m.put("unread", safe(message::unread));
        m.put("chat", safe(chat::unread));
        m.put("mail", safe(mail::unread));
        return Result.ok(m);
    }

    private static <T> T safe(Supplier<Result<T>> s) {
        try {
            Result<T> r = s.get();
            return r == null ? null : r.getData();
        } catch (Exception e) {
            return null;
        }
    }
}
