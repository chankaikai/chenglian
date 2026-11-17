package com.chenglian.scm.workflow;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chenglian.scm.message.MessageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

/**
 * 审批超时提醒：每 15 分钟扫描一次待处理节点。
 * 超过 SLA（默认 24 小时）提醒该角色的处理人并告知发起人；超过升级时限（默认 48 小时）再通知上级。
 * 每个节点每个级别只提醒一次，避免打扰。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReminderJob {

    private final ApprovalStepMapper stepMapper;
    private final WfRemindMapper remindMapper;
    private final WorkflowService workflow;
    private final MessageService messages;

    @Value("${scm.sla.hours:24}")
    private long slaHours;
    @Value("${scm.sla.escalate-hours:48}")
    private long escalateHours;

    @Scheduled(initialDelay = 60_000, fixedDelay = 900_000)
    public void run() {
        try {
            scan();
        } catch (Exception e) {
            log.warn("审批超时提醒执行失败：{}", e.getMessage());
        }
    }

    public void scan() {
        LocalDateTime now = LocalDateTime.now();
        for (ApprovalStep s : stepMapper.selectList(new LambdaQueryWrapper<ApprovalStep>().eq(ApprovalStep::getStatus, "PENDING"))) {
            long hours = Duration.between(workflow.pendingAt(s), now).toHours();
            if (hours < slaHours) {
                continue;
            }
            WfRemind r = remindMapper.selectById(s.getId());
            int level = r == null || r.getLevel() == null ? 0 : r.getLevel();
            String doc = MessageService.docName(s.getDocType()) + " " + s.getDocNo();
            Set<String> excl = new HashSet<>();
            excl.add(s.getSubmitter() == null ? "" : s.getSubmitter());
            int target = hours >= escalateHours ? 2 : 1;
            if (level < 1) {
                messages.sendToRole(s.getRoleCode(), excl, "URGENT", "已超时：" + doc,
                        "节点「" + s.getNodeName() + "」已等待 " + hours + " 小时（时限 " + slaHours + " 小时），请尽快处理",
                        s.getDocType(), s.getDocId(), s.getDocNo());
                messages.send(s.getSubmitter(), "WARN", "审批已超时：" + doc,
                        "正在等待「" + s.getNodeName() + "」，已 " + hours + " 小时，系统已提醒处理人", s.getDocType(), s.getDocId(), s.getDocNo());
                level = 1;
            }
            if (target == 2 && level < 2) {
                String up = "ADMIN";
                messages.sendToRole(up, excl, "URGENT", "升级提醒：" + doc,
                        "节点「" + s.getNodeName() + "」已超时 " + hours + " 小时仍未处理，请协调", s.getDocType(), s.getDocId(), s.getDocNo());
                level = 2;
            }
            if (r == null) {
                r = new WfRemind();
                r.setStepId(s.getId());
                r.setLevel(level);
                r.setUpdatedAt(now);
                remindMapper.insert(r);
            } else if (r.getLevel() == null || r.getLevel() < level) {
                r.setLevel(level);
                r.setUpdatedAt(now);
                remindMapper.updateById(r);
            }
        }
    }
}
