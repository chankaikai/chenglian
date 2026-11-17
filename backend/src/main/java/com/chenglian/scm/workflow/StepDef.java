package com.chenglian.scm.workflow;

/** 审批节点定义：节点名、审批角色、触发原因 */
public record StepDef(String nodeName, String roleCode, String reason) {
}
