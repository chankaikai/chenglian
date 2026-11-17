package com.chenglian.scm.workflow;

/** 业务单据实现此接口，审批结束时由审批引擎回调 */
public interface DocApprovalHandler {
    String docType();

    /** 全部节点通过 */
    void onApproved(Long docId);

    /** 任一节点驳回 */
    void onRejected(Long docId, String comment);
}
