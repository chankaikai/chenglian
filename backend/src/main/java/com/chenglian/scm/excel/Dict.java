package com.chenglian.scm.excel;

import java.util.Map;
import java.util.Set;

/** 导出时的字段中文名和编码翻译。没有中文名的字段（内部 ID、密码等）不会出现在导出里。 */
final class Dict {
    private Dict() {
    }

    static final Map<String, String> TITLE = Map.ofEntries(
            Map.entry("code", "编码"), Map.entry("name", "名称"), Map.entry("spec", "规格"), Map.entry("unit", "单位"),
            Map.entry("category", "分类"), Map.entry("materialType", "类型"), Map.entry("safetyStock", "安全库存"),
            Map.entry("leadTimeDays", "采购提前期(天)"), Map.entry("minPackQty", "最小包装量"), Map.entry("isKey", "关键件"),
            Map.entry("stdCost", "标准成本"), Map.entry("status", "状态"), Map.entry("remark", "备注"),
            Map.entry("contactName", "联系人"), Map.entry("phone", "电话"), Map.entry("address", "地址"),
            Map.entry("paymentTerms", "付款条件"), Map.entry("currency", "币种"), Map.entry("perfGrade", "绩效等级"),
            Map.entry("quotaRatio", "配额比例%"), Map.entry("coopStatus", "合作状态"), Map.entry("region", "区域"),
            Map.entry("salesOwner", "业务员"), Map.entry("creditLimit", "信用额度"), Map.entry("tempCreditLimit", "临时额度"),
            Map.entry("tempCreditExpire", "临时额度到期"), Map.entry("creditStatus", "信用状态"), Map.entry("whType", "仓库类型"),
            Map.entry("managerName", "负责人"), Map.entry("username", "账号"), Map.entry("realName", "姓名"),
            Map.entry("email", "邮箱"), Map.entry("deptName", "部门"), Map.entry("lastLoginAt", "最近登录时间"),
            Map.entry("lastLoginIp", "最近登录IP"), Map.entry("description", "说明"), Map.entry("dataScope", "数据范围"),
            Map.entry("createdBy", "创建人"), Map.entry("createdAt", "创建时间"),
            // 单据通用
            Map.entry("prNo", "采购申请单号"), Map.entry("poNo", "采购订单号"), Map.entry("poNos", "采购订单号"), Map.entry("prNos", "来源申请单"),
            Map.entry("rfqNo", "询价单号"), Map.entry("evalNo", "评估单号"), Map.entry("receiptNo", "收货单号"), Map.entry("iqcNo", "检验单号"),
            Map.entry("ncrNo", "处理单号"), Map.entry("pickNo", "领料单号"), Map.entry("returnNo", "退货/退料单号"), Map.entry("orderNo", "订单号"),
            Map.entry("outNo", "出库单号"), Map.entry("adjustNo", "调整单号"), Map.entry("countNo", "盘点单号"), Map.entry("forecastNo", "预测单号"),
            Map.entry("bomNo", "BOM编号"), Map.entry("invoiceNo", "发票号"), Map.entry("payNo", "付款申请号"), Map.entry("paymentNo", "付款流水号"),
            Map.entry("payReqNo", "付款申请号"), Map.entry("runNo", "运算批次号"), Map.entry("title", "标题"),
            Map.entry("supplierCode", "供应商编码"), Map.entry("supplierName", "供应商"), Map.entry("agentCode", "代理商编码"),
            Map.entry("agentName", "代理商"), Map.entry("materialCode", "物料编码"), Map.entry("materialName", "物料名称"),
            Map.entry("productCode", "成品编码"), Map.entry("productName", "成品名称"), Map.entry("warehouseName", "仓库"),
            Map.entry("batchNo", "批次号"), Map.entry("buyerName", "采购员"), Map.entry("buyer", "采购员账号"),
            Map.entry("applicantName", "申请人"), Map.entry("requesterName", "申请人"), Map.entry("inquirerName", "询价人"),
            Map.entry("evaluatorName", "评估人"), Map.entry("inspectorName", "检验员"), Map.entry("receiverName", "收货人"),
            Map.entry("pickerName", "拣货人"), Map.entry("reviewerName", "复核人"), Map.entry("issuerName", "发料人"),
            Map.entry("leaderName", "负责人"), Map.entry("firstCounterName", "初盘人"), Map.entry("recounterName", "复盘人"),
            Map.entry("salesOwnerName", "业务员"), Map.entry("orderDate", "订单日期"), Map.entry("expectedDate", "预计到货日"),
            Map.entry("requiredDate", "要求日期"), Map.entry("plannedDate", "计划日期"), Map.entry("requestDate", "申请日期"),
            Map.entry("receiptDate", "收货日期"), Map.entry("inspectDate", "检验日期"), Map.entry("rfqDate", "询价日期"),
            Map.entry("deadline", "截止日期"), Map.entry("invoiceDate", "发票日期"), Map.entry("startDate", "开始日期"),
            Map.entry("endDate", "结束日期"), Map.entry("periodStart", "期间起"), Map.entry("effectiveDate", "生效日期"),
            Map.entry("planStart", "计划开工"), Map.entry("planEnd", "计划完工"), Map.entry("actualStart", "实际开工"),
            Map.entry("actualEnd", "实际完工"), Map.entry("shippedAt", "发货时间"), Map.entry("signedAt", "签收时间"),
            Map.entry("receivedAt", "收货时间"), Map.entry("effectiveAt", "生效时间"), Map.entry("execAt", "执行时间"),
            Map.entry("totalAmountTax", "含税总额"), Map.entry("totalAmountNoTax", "未税总额"), Map.entry("totalAmount", "订单总额"),
            Map.entry("amount", "金额"), Map.entry("amountTax", "含税金额"), Map.entry("amountCny", "折合人民币"),
            Map.entry("paidAmount", "已付金额"), Map.entry("diffAmount", "差异金额"), Map.entry("diffRate", "差异率"),
            Map.entry("awardAmount", "定标金额"), Map.entry("lossAmount", "报废损失"), Map.entry("unitPrice", "单价"),
            Map.entry("listPrice", "标准价"), Map.entry("minPrice", "最低价"), Map.entry("taxRate", "税率%"),
            Map.entry("qty", "数量"), Map.entry("planQty", "计划数量"), Map.entry("doneQty", "完成数量"), Map.entry("arrivalQty", "到货数量"),
            Map.entry("sampleQty", "抽样数量"), Map.entry("qualifiedQty", "合格数量"), Map.entry("unqualifiedQty", "不合格数量"),
            Map.entry("ncrQty", "不合格数量"), Map.entry("selectedQty", "挑选合格数"), Map.entry("receivedQty", "已收数量"),
            Map.entry("oldLimit", "调整前额度"), Map.entry("newLimit", "调整后额度"), Map.entry("creditAvail", "可用额度"),
            Map.entry("creditResult", "信用检查结果"), Map.entry("kitStatus", "齐套状态"), Map.entry("priority", "优先级"),
            Map.entry("source", "来源"), Map.entry("reason", "原因"), Map.entry("reasonCategory", "原因分类"), Map.entry("reasonNote", "原因说明"),
            Map.entry("changeType", "变更类型"), Map.entry("changeReason", "变更原因"), Map.entry("versionNo", "版本号"),
            Map.entry("versionType", "版本类型"), Map.entry("bomVersion", "BOM版本"), Map.entry("adjustType", "调整类型"),
            Map.entry("scope", "范围"), Map.entry("horizonDays", "预测天数"), Map.entry("periodType", "周期"),
            Map.entry("totalScore", "综合得分"), Map.entry("grade", "等级"), Map.entry("prevGrade", "评估前等级"), Map.entry("veto", "一票否决"),
            Map.entry("conclusion", "结论"), Map.entry("actionNote", "等级应用"), Map.entry("disposition", "处理方式"),
            Map.entry("responsibility", "责任归属"), Map.entry("major", "重大质量事故"), Map.entry("opinion", "处理意见"),
            Map.entry("result", "检验结论"), Map.entry("execNote", "执行记录"), Map.entry("matchResult", "三单匹配"), Map.entry("matchNote", "匹配说明"),
            Map.entry("specialType", "特殊付款类型"), Map.entry("payMethod", "付款方式"), Map.entry("cardBrand", "卡组织"),
            Map.entry("cardLast4", "卡号尾号"), Map.entry("bankRef", "银行参考号"), Map.entry("ukeyVerified", "U盾验证"),
            Map.entry("carrier", "承运商"), Map.entry("trackingNo", "运单号"), Map.entry("shipAddress", "收货地址"),
            Map.entry("deliveryNoteNo", "送货单号"), Map.entry("qcResult", "质检结果"), Map.entry("qcComment", "质检说明"),
            Map.entry("signRemark", "签收备注"), Map.entry("reviewComment", "复核意见"), Map.entry("varianceNote", "差异说明"),
            Map.entry("pauseReason", "暂停原因"), Map.entry("lineName", "产线"), Map.entry("useForecast", "含预测"), Map.entry("useOrders", "含订单"));

    /** 值是编码、需要翻成中文的字段 */
    static final Set<String> CODE_FIELDS = Set.of("status", "materialType", "whType", "coopStatus", "creditStatus", "creditResult",
            "periodType", "disposition", "responsibility", "result", "kitStatus", "priority", "source", "adjustType", "changeType",
            "versionType", "scope", "specialType", "payMethod", "cardBrand", "matchResult", "grade", "qcResult", "reasonCategory", "category");

    static final Set<String> YES_NO = Set.of("isKey", "major", "veto", "ukeyVerified", "useForecast", "useOrders");

    /** 字段级权限：只有这些角色导出时才带这一列 */
    static final Map<String, Set<String>> FIELD_ROLES = Map.of(
            "stdCost", Set.of("ADMIN", "FINANCE_MANAGER", "FINANCE_ACCOUNTANT", "GM", "SCM_DIRECTOR"));

    static final Map<String, String> CODE = Map.ofEntries(
            Map.entry("DRAFT", "草稿"), Map.entry("PENDING_APPROVAL", "审批中"), Map.entry("REJECTED", "已驳回"), Map.entry("APPROVED", "已审批"),
            Map.entry("CANCELLED", "已作废"), Map.entry("CLOSED", "已关闭"), Map.entry("COMPLETED", "已完成"), Map.entry("EFFECTIVE", "已生效"),
            Map.entry("PARTIAL_CONVERTED", "部分转采购"), Map.entry("CONVERTED", "已转采购"), Map.entry("IN_PROGRESS", "执行中"),
            Map.entry("PARTIAL_RECEIVED", "部分收货"), Map.entry("FULLY_RECEIVED", "全部收货"), Map.entry("WAITING_INSPECTION", "待检"),
            Map.entry("INSPECTING", "检验中"), Map.entry("JUDGED", "已判定"), Map.entry("PROCESSED", "已处理"), Map.entry("PENDING", "待处理"),
            Map.entry("IN_PROCESS", "处理中"), Map.entry("ARCHIVED", "已归档"), Map.entry("INQUIRING", "询价中"), Map.entry("WAITING_COMPARE", "待比价"),
            Map.entry("AWARDED", "已定标"), Map.entry("CONVERTED_TO_PO", "已转订单"), Map.entry("EXPIRED", "已过期"), Map.entry("SUPERSEDED", "已被替代"),
            Map.entry("WAITING_PAYMENT", "待付款"), Map.entry("PARTIAL_PAID", "部分付款"), Map.entry("PAID", "已付款"),
            Map.entry("WAITING_KIT", "待齐套"), Map.entry("KITTED", "已齐套"), Map.entry("READY_TO_START", "待开工"), Map.entry("IN_PRODUCTION", "生产中"),
            Map.entry("EXCEPTION_PAUSED", "异常暂停"), Map.entry("WAITING_QC", "待检验"),
            Map.entry("WAITING_ALLOCATION", "待分货"), Map.entry("PARTIAL_ALLOCATED", "部分分货"), Map.entry("WAITING_SHIPMENT", "待发货"),
            Map.entry("PARTIAL_SHIPPED", "部分发货"), Map.entry("FULLY_SHIPPED", "全部发货"), Map.entry("WAITING_PICK", "待拣货"),
            Map.entry("PICKING", "拣货中"), Map.entry("WAITING_REVIEW", "待复核"), Map.entry("WAITING_SHIP", "待发货"), Map.entry("SHIPPED", "已发货"),
            Map.entry("SIGNED", "已签收"), Map.entry("PARTIAL_SIGNED", "部分签收"), Map.entry("EXCEPTION", "异常"),
            Map.entry("WAITING_RECEIVE", "待收货"), Map.entry("RECEIVING", "收货中"), Map.entry("QC_INSPECTING", "质检中"), Map.entry("WAITING_PROCESS", "待处理"),
            Map.entry("WAITING_COUNT", "待盘点"), Map.entry("COUNTING", "初盘中"), Map.entry("WAITING_RECOUNT", "待复盘"),
            Map.entry("WAITING_ISSUE", "待发料"), Map.entry("ISSUING", "发料中"), Map.entry("ISSUED", "已发完"),
            Map.entry("WAITING_RETURN", "待退料"), Map.entry("RETURNED", "已退料"),
            // 物料、仓库、合作状态
            Map.entry("PART", "零件"), Map.entry("PRODUCT", "成品"), Map.entry("DEFECT", "次品"),
            Map.entry("NORMAL", "正常"), Map.entry("SUSPENDED", "暂停"), Map.entry("ELIMINATED", "淘汰"), Map.entry("FROZEN", "冻结"),
            Map.entry("PASS", "合格"), Map.entry("PARTIAL", "部分合格"), Map.entry("CONCESSION", "让步接收"), Map.entry("REJECT", "拒收"),
            Map.entry("OVER_LIMIT", "超额度"),
            Map.entry("RETURN", "退货"), Map.entry("EXCHANGE", "换货"), Map.entry("SELECT_USE", "挑选使用"), Map.entry("SCRAP", "报废"),
            Map.entry("SUPPLIER", "供应商"), Map.entry("INTERNAL", "内部"), Map.entry("BOTH", "共同"),
            Map.entry("QUARTER", "季度"), Map.entry("HALF", "半年度"), Map.entry("YEAR", "年度"), Map.entry("SPECIAL", "专项"),
            Map.entry("LOW", "低"), Map.entry("URGENT", "紧急"), Map.entry("HIGH", "高"),
            Map.entry("MANUAL", "手工追加"), Map.entry("MRP", "MRP自动"), Map.entry("SALES", "销售订单转化"),
            Map.entry("BANK_TRANSFER", "银行转账"), Map.entry("CARD", "银行卡"), Map.entry("VISA", "Visa"), Map.entry("MASTERCARD", "Mastercard"),
            Map.entry("UNIONPAY", "银联"), Map.entry("AMEX", "美国运通"),
            Map.entry("PREPAY", "预付款"), Map.entry("NO_INVOICE", "无发票付款"), Map.entry("OVERDUE", "超期付款"),
            Map.entry("TEMP_RAISE", "临时提额"), Map.entry("PERM_RAISE", "永久提额"), Map.entry("REDUCE", "降额"), Map.entry("FREEZE", "冻结"), Map.entry("UNFREEZE", "恢复"),
            Map.entry("FULL", "全盘"), Map.entry("ECN", "工程变更"), Map.entry("COST", "降本替代"), Map.entry("SUPPLY", "供应调整"),
            Map.entry("ORIGINAL", "原始"), Map.entry("ADJUSTED", "调整"), Map.entry("FINAL", "最终共识"),
            Map.entry("COMPANY", "公司级"), Map.entry("DEPT", "部门级"), Map.entry("SELF", "个人级"), Map.entry("OTHER", "其他"));
}
