package com.chenglian.scm.workflow;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("wf_approval_step")
public class ApprovalStep {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String docType;
    private Long docId;
    private String docNo;
    private Integer roundNo;
    private Integer seq;
    private String nodeName;
    private String roleCode;
    private String reason;
    /** WAITING 未轮到 / PENDING 待审批 / APPROVED / REJECTED / SKIPPED */
    private String status;
    private String submitter;
    private String approver;
    private String approverName;
    private String comment;
    /** 转交后的指定处理人（为空则按角色处理） */
    private String assignee;
    private LocalDateTime actedAt;
    private LocalDateTime createdAt;
}
