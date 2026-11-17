package com.chenglian.scm.workflow;

import com.chenglian.scm.common.Result;
import com.chenglian.scm.security.CurrentUser;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/workflow")
@RequiredArgsConstructor
public class WorkflowController {

    private final WorkflowService service;
    private final FlowGuide guide;

    @Data
    public static class ActReq {
        private String comment;
    }

    @GetMapping("/todo")
    public Result<List<TodoView>> todo() {
        return Result.ok(service.todoViews(CurrentUser.get()));
    }

    @GetMapping("/todo-count")
    public Result<Map<String, Long>> todoCount() {
        return Result.ok(Map.of("count", service.todoCount(CurrentUser.get())));
    }

    @GetMapping("/todo-breakdown")
    public Result<Map<String, Long>> todoBreakdown() {
        return Result.ok(service.todoBreakdown(CurrentUser.get()));
    }

    @GetMapping("/pending-info")
    public Result<Map<String, Object>> pendingInfo(@RequestParam String docType, @RequestParam Long docId) {
        return Result.ok(service.pendingInfo(docType, docId));
    }

    /** 某张单据所在链路：关联单据、当前环节、下一步该谁办 */
    @GetMapping("/flow")
    public Result<Map<String, Object>> flow(@RequestParam String kind, @RequestParam Long id) {
        return Result.ok(guide.flow(kind, id));
    }

    /** 待我办理：审批之外需要本人动手的单据 */
    @GetMapping("/actions")
    public Result<List<Map<String, Object>>> actions() {
        return Result.ok(guide.actions(CurrentUser.get()));
    }

    @GetMapping("/done")
    public Result<List<ApprovalStep>> done() {
        return Result.ok(service.done(CurrentUser.get()));
    }

    @PostMapping("/{id}/approve")
    public Result<Void> approve(@PathVariable Long id, @RequestBody(required = false) ActReq req) {
        service.act(id, true, req == null ? null : req.getComment(), CurrentUser.get());
        return Result.ok();
    }

    @Data
    public static class TransferReq {
        private String to;
        private String comment;
    }

    @Data
    public static class WithdrawReq {
        private String docType;
        private Long docId;
    }

    /** 可转交的同事（同一角色） */
    @GetMapping("/{id}/transfer-candidates")
    public Result<List<Map<String, String>>> candidates(@PathVariable Long id) {
        return Result.ok(service.transferCandidates(id, CurrentUser.get()));
    }

    @PostMapping("/{id}/transfer")
    public Result<Void> transfer(@PathVariable Long id, @RequestBody TransferReq req) {
        service.transfer(id, req.getTo(), req.getComment(), CurrentUser.get());
        return Result.ok();
    }

    /** 发起人撤回审批中的单据 */
    @PostMapping("/withdraw")
    public Result<Void> withdraw(@RequestBody WithdrawReq req) {
        service.withdraw(req.getDocType(), req.getDocId(), CurrentUser.get());
        return Result.ok();
    }

    @PostMapping("/{id}/reject")
    public Result<Void> reject(@PathVariable Long id, @RequestBody(required = false) ActReq req) {
        service.act(id, false, req == null ? null : req.getComment(), CurrentUser.get());
        return Result.ok();
    }
}
