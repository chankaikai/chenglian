package com.chenglian.scm.workflow;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/** 待办列表项：审批步骤 + 等待时长、截止时间和分组 */
@Data
@EqualsAndHashCode(callSuper = true)
public class TodoView extends ApprovalStep {
    private LocalDateTime pendingAt;
    private LocalDateTime dueAt;
    private long waitMinutes;
    /** OVERDUE 已超时 / TODAY 今日需处理 / SOON 即将超时 / NORMAL 普通 */
    private String urgency;
    private String docName;
}
