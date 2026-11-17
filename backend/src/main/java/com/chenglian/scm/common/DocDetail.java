package com.chenglian.scm.common;

import com.chenglian.scm.workflow.ApprovalStep;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

/** 单据详情：表头 + 明细 + 审批记录 */
@Data
@AllArgsConstructor
public class DocDetail<H, I> {
    private H head;
    private List<I> items;
    private List<ApprovalStep> approvals;
}
