package com.chenglian.scm.workflow;

import com.chenglian.scm.message.MessageService;
import com.chenglian.scm.message.SysMessageMapper;
import com.chenglian.scm.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 跨部门流转指引：审批引擎只管「单据内部的审批节点」，单据通过后该轮到哪个部门、做什么，由这里的目录说明。
 * 三个用途：① 单据详情里显示「现在在哪一步、谁来办、办完去哪」和整条链路上的关联单据；
 * ② 「待我办理」清单（审批之外，需要本人动手的单据）；③ 单据流转到下一个部门时站内信通知对方。
 */
@Service
@RequiredArgsConstructor
public class FlowGuide {

    private final JdbcTemplate jdbc;
    private final MessageService messages;
    private final SysMessageMapper msgMapper;

    /** 一条指引：某类单据处于某些状态时，由哪些角色做什么、做完会怎样 */
    record Entry(String kind, String stage, Set<String> statuses, List<String> roles, String doWhat, String then, String route, boolean todo) {}

    /** 链路上的一个环节 */
    record Stage(String key, String name, String table, String noCol, String route, Set<String> done, List<String> roles, String hint) {}

    private static Entry e(String kind, String stage, String statuses, String roles, String doWhat, String then, String route, boolean todo) {
        return new Entry(kind, stage, new LinkedHashSet<>(Arrays.asList(statuses.split(","))),
                roles.isEmpty() ? List.of() : Arrays.asList(roles.split(",")), doWhat, then, route, todo);
    }

    private static final List<Entry> CATALOG = List.of(
            // —— 采购申请 ——
            e("PR", "采购申请", "DRAFT", "PLANNER,PLAN_MANAGER", "补全需求后提交审批", "提交后先由计划主管审批；金额大或紧急时会加签供应链负责人、采购主管", "/purchase/requests", true),
            e("PR", "采购申请", "PENDING_APPROVAL", "", "等待审批人处理", "全部节点通过后，由采购部的采购员据此创建采购订单", "/purchase/requests", false),
            e("PR", "采购申请", "APPROVED,PARTIAL_CONVERTED", "BUYER,BUY_MANAGER", "采购员据此创建采购订单（可先做询价比价）", "订单提交后由采购主管审批；新供应商、含税≥10万、≥50万还会加签供应链负责人、财务经理、总经理", "/purchase/orders", true),
            e("PR", "采购申请", "CONVERTED", "", "已全部转为采购订单", "后续请在对应的采购订单里跟进", "/purchase/orders", false),
            e("PR", "采购申请", "REJECTED", "PLANNER,PLAN_MANAGER", "发起人按驳回原因修改后重新提交", "重新走审批", "/purchase/requests", true),
            // —— 采购订单 ——
            e("PO", "采购订单", "DRAFT", "BUYER,BUY_MANAGER", "核对供应商、价格、交期后提交审批", "先由采购主管审批，再按金额与风险加签", "/purchase/orders", true),
            e("PO", "采购订单", "PENDING_APPROVAL", "", "等待审批人处理", "审批通过后订单生效，由仓库在供应商到货时办理收货", "/purchase/orders", false),
            e("PO", "采购订单", "APPROVED,IN_PROGRESS,PARTIAL_RECEIVED", "WAREHOUSE_KEEPER,WAREHOUSE_MANAGER", "订单已生效。供应商到货后，仓库在「收货管理」对照订单登记收货", "收货后系统自动生成来料检验单，由质检员检验；合格的数量才会入库", "/warehouse/receipts", true),
            e("PO", "采购订单", "FULLY_RECEIVED", "BUYER,BUY_MANAGER", "货已收齐。等质检处理完，再登记发票并发起付款申请", "付款申请审批通过后由出纳付款", "/finance/payables", false),
            e("PO", "采购订单", "REJECTED", "BUYER,BUY_MANAGER", "发起人按驳回原因修改后重新提交", "重新走审批", "/purchase/orders", true),
            // —— 收货与来料检验 ——
            e("RECEIPT", "到货收货", "RECEIVED", "QC_INSPECTOR,QC_MANAGER", "已收货，系统已为每个物料行生成来料检验单", "质检员在「来料检验」里检验；合格数量自动入库，不合格的转不合格品处理", "/quality/iqc", false),
            e("IQC", "来料检验", "WAITING_INSPECTION", "QC_INSPECTOR,QC_MANAGER", "开始来料检验", "判定合格→自动入库；部分合格/拒收→生成不合格品处理单；让步接收→质量主管+技术负责人审批", "/quality/iqc", true),
            e("IQC", "来料检验", "INSPECTING", "QC_INSPECTOR,QC_MANAGER", "录入检验数量和结果，提交判定", "判定后合格品自动入库", "/quality/iqc", true),
            e("IQC", "来料检验", "JUDGED", "QC_MANAGER", "判定为部分合格/拒收/让步，需要处理不合格品", "按处置方式（退货、换货、让步、挑选、报废）执行，采购与供应商对接", "/quality/ncr", false),
            e("IQC", "来料检验", "PROCESSED", "BUYER,BUY_MANAGER", "检验处理完毕，合格品已入库，可被组装领用或销售", "采购员核对发票后发起付款申请", "/finance/payables", false),
            e("NCR", "不合格品处理", "PENDING", "QC_INSPECTOR,QC_MANAGER", "来料检验不合格后自动生成。填写处置方式（退货/换货/让步/挑选/报废）和责任方后提交审批", "质量主管审批；退换货加采购主管，让步/挑选加技术负责人，重大让步加供应链负责人，报废加财务备案", "/quality/ncr", true),
            e("NCR", "不合格品处理", "PENDING_APPROVAL", "", "等待审批人处理", "通过后进入「处理中」：退货/换货由采购员联系供应商执行，其余由仓库执行", "/quality/ncr", false),
            e("NCR", "不合格品处理", "IN_PROCESS", "BUYER,WAREHOUSE_KEEPER", "按处置方式执行：退货/换货由采购员联系供应商并登记；挑选使用、让步接收、报废由仓库保管员执行", "执行完成后由质量主管核对并关闭", "/quality/ncr", true),
            e("NCR", "不合格品处理", "COMPLETED", "QC_MANAGER", "处置已执行完毕，请质量主管核对并关闭", "关闭后这批来料异常处理结束", "/quality/ncr", true),
            e("NCR", "不合格品处理", "REJECTED", "QC_INSPECTOR,QC_MANAGER", "按驳回原因调整处置方案后重新提交", "重新走审批", "/quality/ncr", true),
            // —— 询价比价 ——
            e("RFQ", "询价比价", "DRAFT", "BUYER,BUY_MANAGER", "选择询价物料和供应商后发布询价", "供应商报价期间由采购员录入各家报价", "/purchase/rfqs", true),
            e("RFQ", "询价比价", "INQUIRING", "BUYER,BUY_MANAGER", "录入各供应商的报价；报价齐了或到截止时间后「结束报价」", "结束报价后进入比价", "/purchase/rfqs", true),
            e("RFQ", "询价比价", "WAITING_COMPARE", "BUYER,BUY_MANAGER", "查看比价表，选择中标供应商并提交定标", "采购主管审批定标；金额≥20万或新供应商中标加签供应链负责人", "/purchase/rfqs", true),
            e("RFQ", "询价比价", "PENDING_APPROVAL", "", "等待审批人处理", "通过后可一键转为采购订单；被驳回会退回比价重新定标", "/purchase/rfqs", false),
            e("RFQ", "询价比价", "AWARDED", "BUYER,BUY_MANAGER", "定标已通过，请一键生成采购订单", "生成的采购订单仍需走订单审批，通过后由仓库收货", "/purchase/orders", true),
            e("RFQ", "询价比价", "CONVERTED_TO_PO", "", "已生成采购订单", "后续请在采购订单里跟进审批和收货", "/purchase/orders", false),
            // —— 供应商评估 ——
            e("SUPEVAL", "供应商评估", "DRAFT", "BUYER,BUY_MANAGER", "核对系统统计的交期、质量等指标，补充意见后提交", "采购主管复核，供应链负责人确认等级", "/purchase/evals", true),
            e("SUPEVAL", "供应商评估", "PENDING_APPROVAL", "", "等待复核/审批人处理", "生效后供应商等级更新，等级较低的供应商后续下单会加签供应链负责人", "/purchase/evals", false),
            e("SUPEVAL", "供应商评估", "EFFECTIVE", "", "评估已生效，供应商等级已更新", "作用于后续采购订单的审批", "/purchase/orders", false),
            e("SUPEVAL", "供应商评估", "REJECTED", "BUYER,BUY_MANAGER", "按驳回意见修改后重新提交", "重新走复核", "/purchase/evals", true),
            // —— 库存盘点 ——
            e("COUNT", "库存盘点", "DRAFT", "WAREHOUSE_MANAGER", "核对盘点范围后下发盘点", "保管员初盘、复盘", "/inventory/counts", true),
            e("COUNT", "库存盘点", "WAITING_COUNT", "WAREHOUSE_KEEPER,WAREHOUSE_MANAGER", "开始初盘", "录入初盘数量后进入复盘", "/inventory/counts", true),
            e("COUNT", "库存盘点", "COUNTING", "WAREHOUSE_KEEPER,WAREHOUSE_MANAGER", "录入初盘数量并提交", "提交后进入复盘", "/inventory/counts", true),
            e("COUNT", "库存盘点", "WAITING_RECOUNT", "WAREHOUSE_KEEPER,WAREHOUSE_MANAGER", "复盘并提交", "账实一致直接生效；有差异提交审批：仓储主管，差异大加财务经理、供应链负责人", "/inventory/counts", true),
            e("COUNT", "库存盘点", "PENDING_APPROVAL", "", "等待审批人处理", "通过后系统按差异自动调整库存", "/inventory/counts", false),
            e("COUNT", "库存盘点", "EFFECTIVE", "", "盘点已生效，库存已按差异调整", "最新库存可在库存查询里查看", "/inventory/stock", false),
            // —— 销售退货 ——
            e("SRET", "代理商退货", "DRAFT", "SALES,SALES_MANAGER", "核对订单和退货明细后提交审核", "销售主管审核；金额≥10万、质量问题批量退货加签销售总监", "/sales/returns", true),
            e("SRET", "代理商退货", "PENDING_APPROVAL", "", "等待审核人处理", "通过后等代理商寄回，由仓库收货", "/sales/returns", false),
            e("SRET", "代理商退货", "WAITING_RECEIVE,RECEIVING", "WAREHOUSE_KEEPER,WAREHOUSE_MANAGER", "代理商寄回后，仓库登记收货（先入次品仓）", "收货后质检员检验退回商品", "/sales/returns", true),
            e("SRET", "代理商退货", "WAITING_QC,QC_INSPECTING", "QC_INSPECTOR,QC_MANAGER", "检验退回商品，区分可恢复销售、需维修、报废", "检验后由质量主管/仓储主管处理库存", "/sales/returns", true),
            e("SRET", "代理商退货", "WAITING_PROCESS,IN_PROCESS", "QC_MANAGER,WAREHOUSE_MANAGER", "按检验结果处理：恢复可售、维修、报废或退供应商", "处理完成后退货单完成，销售主管可关闭", "/sales/returns", true),
            e("SRET", "代理商退货", "COMPLETED", "SALES_MANAGER", "退货已处理完毕，可关闭退货单", "关闭后这笔退货结束", "/sales/returns", false),
            e("SRET", "代理商退货", "REJECTED", "SALES,SALES_MANAGER", "按驳回原因修改后重新提交", "重新走审核", "/sales/returns", true),
            // —— 信用额度调整 ——
            e("CA", "信用调整", "DRAFT", "SALES,SALES_MANAGER", "填写调整类型、金额和原因后提交审批", "销售主管确认业务必要性，财务经理审批，大额或幅度大加总经理", "/sales/credit", true),
            e("CA", "信用调整", "PENDING_APPROVAL", "", "等待审批人处理", "通过后新额度立即生效，影响该代理商之后的销售订单信用校验", "/sales/credit", false),
            e("CA", "信用调整", "EFFECTIVE", "", "额度调整已生效", "之后该代理商下单按新额度校验", "/sales/orders", false),
            e("CA", "信用调整", "REJECTED", "SALES,SALES_MANAGER", "按驳回原因修改后重新提交", "重新走审批", "/sales/credit", true),
            // —— BOM 与组装 ——
            e("BOM", "BOM", "DRAFT", "PLANNER,PLAN_MANAGER", "完善物料清单后提交审批", "审批通过后 BOM 生效", "/assembly/boms", true),
            e("BOM", "BOM", "PENDING_APPROVAL", "", "等待审批人处理", "生效后计划员才能据此创建组装工单", "/assembly/boms", false),
            e("BOM", "BOM", "EFFECTIVE", "PLANNER,PLAN_MANAGER", "BOM 已生效，可以创建组装工单", "工单创建后系统检查物料是否齐套，缺料可一键生成采购申请", "/assembly/orders", false),
            e("ASM", "组装工单", "WAITING_KIT", "PLANNER,PLAN_MANAGER", "物料未齐套。查看缺料，缺的物料可一键生成采购申请（走采购流程）", "物料齐套后由组装班长确认接收", "/assembly/orders", true),
            e("ASM", "组装工单", "KITTED", "ASSEMBLY_LEADER", "物料已齐套，请组装班长确认接收工单", "接收后点击开工，系统生成领料单交给仓库发料", "/assembly/orders", true),
            e("ASM", "组装工单", "READY_TO_START", "ASSEMBLY_LEADER", "确认开工", "开工后系统生成领料单，仓库按单发料", "/assembly/orders", true),
            e("ASM", "组装工单", "IN_PRODUCTION", "ASSEMBLY_LEADER,ASSEMBLY_WORKER", "领料、组装并报工；全部完成后提交成品检验", "质检员做成品检验，合格后工单完成并由仓库办理成品入库", "/assembly/orders", true),
            e("ASM", "组装工单", "EXCEPTION_PAUSED", "ASSEMBLY_LEADER", "处理暂停原因后恢复生产", "恢复后继续生产", "/assembly/orders", true),
            e("ASM", "组装工单", "WAITING_QC", "QC_INSPECTOR,QC_MANAGER", "成品检验（OQC）", "合格→工单完成，仓库办理成品入库；不合格→退回返工", "/assembly/orders", true),
            e("ASM", "组装工单", "COMPLETED", "WAREHOUSE_KEEPER,WAREHOUSE_MANAGER", "检验合格。仓库在「成品入库」页点「办理入库」（也可在工单详情里直接办理）", "入库后成品库存增加，销售才能分货发货", "/assembly/fg-receipts", true),
            e("PICK", "领料发料", "WAITING_ISSUE,ISSUING", "WAREHOUSE_KEEPER,WAREHOUSE_MANAGER", "按领料单发料给组装班", "发完后组装工开始组装", "/assembly/picks", true),
            // —— 销售与出库 ——
            e("SO", "销售订单", "DRAFT", "SALES,SALES_MANAGER", "核对价格、库存、信用后提交审批", "销售主管审批；超信用额度加财务、单笔≥20万加销售总监", "/sales/orders", true),
            e("SO", "销售订单", "PENDING_APPROVAL", "", "等待审批人处理", "审批通过后，由销售主管分货并生成出库单", "/sales/orders", false),
            e("SO", "销售订单", "WAITING_ALLOCATION,PARTIAL_ALLOCATED", "SALES_MANAGER", "审批已通过，请销售主管分货（按库存分配数量）并生成出库单", "仓库按出库单拣货、复核、发货", "/sales/orders", true),
            e("SO", "销售订单", "WAITING_SHIPMENT,PARTIAL_SHIPPED", "WAREHOUSE_KEEPER,WAREHOUSE_MANAGER", "已有出库单，仓库按单拣货发货", "发货后代理商签收，订单完成", "/sales/outbounds", false),
            e("SO", "销售订单", "FULLY_SHIPPED", "SALES,SALES_MANAGER", "已全部发货，跟进代理商签收", "签收后订单完成", "/sales/outbounds", false),
            e("OUT", "成品出库", "WAITING_PICK,PICKING", "WAREHOUSE_KEEPER,WAREHOUSE_MANAGER", "按出库单拣货，录入实拣数量", "拣完提交复核", "/sales/outbounds", true),
            e("OUT", "成品出库", "WAITING_REVIEW", "WAREHOUSE_KEEPER,WAREHOUSE_MANAGER", "复核拣货结果", "复核通过后发货", "/sales/outbounds", true),
            e("OUT", "成品出库", "WAITING_SHIP", "WAREHOUSE_KEEPER,WAREHOUSE_MANAGER", "填写物流信息并确认发货", "发货后由销售跟进代理商签收", "/sales/outbounds", true),
            e("OUT", "成品出库", "SHIPPED", "SALES,SALES_MANAGER", "已发货，跟进代理商签收", "签收后订单完成", "/sales/outbounds", false),
            // —— 付款 ——
            e("PAY", "付款申请", "DRAFT", "BUYER,BUY_MANAGER", "选择已收货的订单、核对发票后提交审批", "按金额和特殊情形由采购主管、财务等审批", "/finance/pay-reqs", true),
            e("PAY", "付款申请", "PENDING_APPROVAL", "", "等待审批人处理", "审批通过后由出纳付款", "/finance/pay-reqs", false),
            e("PAY", "付款申请", "APPROVED,WAITING_PAYMENT,PARTIAL_PAID", "CASHIER,FINANCE_MANAGER", "审批已通过，请出纳付款", "付清后单据完成，对应订单应付核销", "/finance/pay-reqs", true));

    private static final Map<String, String> TABLE = Map.ofEntries(
            Map.entry("PR", "pur_request:pr_no"), Map.entry("PO", "pur_order:po_no"), Map.entry("RECEIPT", "wh_receipt:receipt_no"),
            Map.entry("IQC", "qc_iqc:iqc_no"), Map.entry("NCR", "qc_ncr:ncr_no"), Map.entry("BOM", "bom_header:bom_no"),
            Map.entry("ASM", "asm_order:order_no"), Map.entry("PICK", "asm_pick:pick_no"), Map.entry("SO", "sal_order:order_no"),
            Map.entry("OUT", "sal_outbound:out_no"), Map.entry("PAY", "fin_pay_req:pay_no"), Map.entry("RFQ", "pur_rfq:rfq_no"),
            Map.entry("SUPEVAL", "sup_eval:eval_no"), Map.entry("COUNT", "inv_count:count_no"), Map.entry("SRET", "sal_return:return_no"), Map.entry("CA", "sal_credit_adjust:adjust_no"));

    /** 单据在消息里跳转用的审批类型（没有审批的单据传 null） */
    private static final Map<String, String> MSG_TYPE = Map.ofEntries(
            Map.entry("PR", "PR"), Map.entry("PO", "PO"), Map.entry("BOM", "BOM"), Map.entry("SO", "SAL_ORDER"), Map.entry("PAY", "PAY_REQ"),
            Map.entry("NCR", "NCR"), Map.entry("RFQ", "RFQ_AWARD"), Map.entry("SUPEVAL", "SUP_EVAL"), Map.entry("COUNT", "INV_COUNT"),
            Map.entry("SRET", "SAL_RETURN"), Map.entry("CA", "CREDIT_ADJ"));

    private static final List<Stage> PROCURE = List.of(
            new Stage("PR", "采购申请", "pur_request", "pr_no", "/purchase/requests", Set.of("CONVERTED", "CLOSED"), List.of("PLANNER", "PLAN_MANAGER"), "计划员提采购申请，计划主管审批"),
            new Stage("RFQ", "询价比价", "pur_rfq", "rfq_no", "/purchase/rfqs", Set.of("CONVERTED_TO_PO"), List.of("BUYER"), "金额大或新供应商时，采购员发询价、录报价、定标"),
            new Stage("PO", "采购订单", "pur_order", "po_no", "/purchase/orders", Set.of("FULLY_RECEIVED", "CLOSED"), List.of("BUYER", "BUY_MANAGER"), "采购员据申请下订单，采购主管审批"),
            new Stage("RECEIPT", "到货收货", "wh_receipt", "receipt_no", "/warehouse/receipts", Set.of("RECEIVED"), List.of("WAREHOUSE_KEEPER"), "供应商到货后仓库保管员收货"),
            new Stage("IQC", "来料检验", "qc_iqc", "iqc_no", "/quality/iqc", Set.of("PROCESSED"), List.of("QC_INSPECTOR"), "质检员检验，合格品自动入库"),
            new Stage("NCR", "不合格品处理", "qc_ncr", "ncr_no", "/quality/ncr", Set.of("COMPLETED", "CLOSED"), List.of("QC_MANAGER"), "检验不合格时才产生：质量主管定处置方案，采购/仓库执行"),
            new Stage("PAY", "付款申请", "fin_pay_req", "pay_no", "/finance/pay-reqs", Set.of("PAID", "CLOSED"), List.of("BUYER"), "采购员核对发票后申请付款，出纳付款"));
    private static final List<Stage> ASSEMBLY = List.of(
            new Stage("BOM", "BOM", "bom_header", "bom_no", "/assembly/boms", Set.of("EFFECTIVE", "EXPIRED"), List.of("PLANNER"), "计划员维护 BOM，审批后生效"),
            new Stage("ASM", "组装工单", "asm_order", "order_no", "/assembly/orders", Set.of("COMPLETED", "CLOSED"), List.of("PLANNER", "ASSEMBLY_LEADER"), "计划员建工单，班长接收开工，质检员验成品"),
            new Stage("PICK", "领料发料", "asm_pick", "pick_no", "/assembly/picks", Set.of("ISSUED"), List.of("WAREHOUSE_KEEPER"), "开工后仓库按领料单发料"));
    private static final List<Stage> SALES = List.of(
            new Stage("SO", "销售订单", "sal_order", "order_no", "/sales/orders", Set.of("FULLY_SHIPPED", "COMPLETED"), List.of("SALES", "SALES_MANAGER"), "销售下单，主管审批后分货"),
            new Stage("OUT", "成品出库", "sal_outbound", "out_no", "/sales/outbounds", Set.of("SHIPPED", "SIGNED"), List.of("WAREHOUSE_KEEPER"), "仓库拣货、复核、发货"),
            new Stage("SRET", "代理商退货", "sal_return", "return_no", "/sales/returns", Set.of("COMPLETED", "CLOSED"), List.of("SALES"), "代理商退货时才产生：销售审核，仓库收货，质检，处理库存"));
    private static final List<Stage> EVAL = List.of(
            new Stage("SUPEVAL", "供应商评估", "sup_eval", "eval_no", "/purchase/evals", Set.of("EFFECTIVE", "ARCHIVED"), List.of("BUYER"), "采购员发起，采购主管复核，供应链负责人确认等级"));
    private static final List<Stage> COUNTING = List.of(
            new Stage("COUNT", "库存盘点", "inv_count", "count_no", "/inventory/counts", Set.of("EFFECTIVE"), List.of("WAREHOUSE_MANAGER"), "仓储主管下发，保管员初盘复盘，有差异审批后调账"));
    private static final List<Stage> CREDIT = List.of(
            new Stage("CA", "信用调整", "sal_credit_adjust", "adjust_no", "/sales/credit", Set.of("EFFECTIVE"), List.of("SALES"), "销售发起，主管确认，财务经理审批"));
    /** 允许没有关联单据的环节：显示「无需」而不是「尚未开始」 */
    private static final Set<String> OPTIONAL = Set.of("NCR", "SRET", "RFQ");
    private static final Set<String> DEAD = Set.of("CANCELLED", "REJECTED");

    // ------------------------------------------------------------------ 目录查询

    private Entry find(String kind, String status) {
        for (Entry x : CATALOG) if (x.kind().equals(kind) && x.statuses().contains(status)) return x;
        return null;
    }

    private Map<String, String> roleNames() {
        Map<String, String> m = new HashMap<>();
        jdbc.query("SELECT code, name FROM sys_role", rs -> { m.put(rs.getString(1), rs.getString(2)); });
        return m;
    }

    private Map<String, Object> view(Entry x, Map<String, String> rn) {
        if (x == null) return null;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("stage", x.stage());
        m.put("roles", x.roles().stream().map(c -> rn.getOrDefault(c, c)).toList());
        List<String> people = new ArrayList<>();
        for (String c : x.roles()) for (String n : msgMapper.namesOfRole(c)) if (!people.contains(n) && people.size() < 8) people.add(n);
        m.put("people", people);
        m.put("doWhat", x.doWhat());
        m.put("then", x.then());
        m.put("route", x.route());
        m.put("todo", x.todo());
        return m;
    }

    // ------------------------------------------------------------------ 单据详情里的流转图

    private static String ids(Collection<Long> s) { return s.isEmpty() ? "0" : s.stream().map(String::valueOf).collect(Collectors.joining(",")); }

    private Set<Long> longs(String sql) {
        Set<Long> r = new LinkedHashSet<>();
        for (Map<String, Object> row : jdbc.queryForList(sql)) { Object o = row.values().iterator().next(); if (o != null) r.add(((Number) o).longValue()); }
        return r;
    }

    /** 以某张单据为起点，返回它所在链路的所有关联单据、当前环节和下一步指引 */
    public Map<String, Object> flow(String kind, long id) {
        Map<String, String> rn = roleNames();
        List<Stage> stages;
        Map<String, Set<Long>> docs = new LinkedHashMap<>();
        switch (kind) {
            case "PR", "RFQ", "PO", "RECEIPT", "IQC", "NCR", "PAY" -> {
                stages = PROCURE;
                Set<Long> po = new LinkedHashSet<>(), pr = new LinkedHashSet<>();
                switch (kind) {
                    case "PR" -> { pr.add(id); po = longs("SELECT DISTINCT i.po_id FROM pur_order_item i JOIN pur_request_item r ON r.id=i.pr_item_id WHERE r.pr_id=" + id); }
                    case "RFQ" -> po = longs("SELECT o.id FROM pur_order o JOIN pur_rfq r ON FIND_IN_SET(o.po_no, r.po_nos) WHERE o.deleted=0 AND r.id=" + id);
                    case "NCR" -> po = longs("SELECT po_id FROM qc_ncr WHERE id=" + id);
                    case "PO" -> po.add(id);
                    case "RECEIPT" -> po = longs("SELECT po_id FROM wh_receipt WHERE id=" + id);
                    case "IQC" -> po = longs("SELECT po_id FROM qc_iqc WHERE id=" + id);
                    default -> po = longs("SELECT DISTINCT po_id FROM fin_pay_req_item WHERE pay_id=" + id);
                }
                if (!"PR".equals(kind)) pr = longs("SELECT DISTINCT r.pr_id FROM pur_order_item i JOIN pur_request_item r ON r.id=i.pr_item_id WHERE i.po_id IN (" + ids(po) + ")");
                docs.put("PR", pr); docs.put("PO", po);
                docs.put("RFQ", "RFQ".equals(kind) ? new LinkedHashSet<>(Set.of(id)) : longs("SELECT DISTINCT r.id FROM pur_rfq r JOIN pur_order o ON FIND_IN_SET(o.po_no, r.po_nos) WHERE r.deleted=0 AND o.id IN (" + ids(po) + ")"));
                docs.put("NCR", "NCR".equals(kind) ? new LinkedHashSet<>(Set.of(id)) : longs("SELECT id FROM qc_ncr WHERE deleted=0 AND po_id IN (" + ids(po) + ")"));
                docs.put("RECEIPT", "RECEIPT".equals(kind) ? new LinkedHashSet<>(Set.of(id)) : longs("SELECT id FROM wh_receipt WHERE deleted=0 AND po_id IN (" + ids(po) + ")"));
                docs.put("IQC", longs("SELECT id FROM qc_iqc WHERE deleted=0 AND po_id IN (" + ids(po) + ")"));
                docs.put("PAY", "PAY".equals(kind) ? new LinkedHashSet<>(Set.of(id)) : longs("SELECT DISTINCT pay_id FROM fin_pay_req_item WHERE po_id IN (" + ids(po) + ")"));
            }
            case "BOM", "ASM", "PICK" -> {
                stages = ASSEMBLY;
                Set<Long> bom, asm, pick;
                switch (kind) {
                    case "BOM" -> { bom = new LinkedHashSet<>(Set.of(id)); asm = longs("SELECT id FROM asm_order WHERE deleted=0 AND bom_id=" + id); }
                    case "ASM" -> { asm = new LinkedHashSet<>(Set.of(id)); bom = longs("SELECT bom_id FROM asm_order WHERE id=" + id); }
                    default -> { asm = longs("SELECT order_id FROM asm_pick WHERE id=" + id); bom = longs("SELECT bom_id FROM asm_order WHERE id IN (" + ids(asm) + ")"); }
                }
                pick = longs("SELECT id FROM asm_pick WHERE order_id IN (" + ids(asm) + ")");
                docs.put("BOM", bom); docs.put("ASM", asm); docs.put("PICK", pick);
            }
            case "SO", "OUT", "SRET" -> {
                stages = SALES;
                Set<Long> so = "SO".equals(kind) ? new LinkedHashSet<>(Set.of(id))
                        : "SRET".equals(kind) ? longs("SELECT order_id FROM sal_return WHERE id=" + id) : longs("SELECT order_id FROM sal_outbound WHERE id=" + id);
                docs.put("SO", so);
                docs.put("OUT", longs("SELECT id FROM sal_outbound WHERE order_id IN (" + ids(so) + ")"));
                docs.put("SRET", "SRET".equals(kind) ? new LinkedHashSet<>(Set.of(id)) : longs("SELECT id FROM sal_return WHERE deleted=0 AND order_id IN (" + ids(so) + ")"));
            }
            case "SUPEVAL" -> { stages = EVAL; docs.put("SUPEVAL", new LinkedHashSet<>(Set.of(id))); }
            case "COUNT" -> { stages = COUNTING; docs.put("COUNT", new LinkedHashSet<>(Set.of(id))); }
            case "CA" -> { stages = CREDIT; docs.put("CA", new LinkedHashSet<>(Set.of(id))); }
            default -> { return null; }
        }

        List<Map<String, Object>> out = new ArrayList<>();
        String currentKey = null;
        for (Stage s : stages) {
            List<Map<String, Object>> list = new ArrayList<>();
            boolean active = false, allDone = true, any = false;
            for (Long d : docs.getOrDefault(s.key(), Set.of())) {
                List<Map<String, Object>> r = jdbc.queryForList("SELECT " + s.noCol() + " AS no, status FROM " + s.table() + " WHERE id=" + d + " AND deleted=0");
                if (r.isEmpty()) continue;
                String st = String.valueOf(r.get(0).get("status"));
                any = true;
                boolean dead = DEAD.contains(st), done = s.done().contains(st);
                if (!dead && !done) { active = true; allDone = false; }
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", d); m.put("no", r.get(0).get("no")); m.put("status", st);
                m.put("self", s.key().equals(kind) && d == id);
                m.put("action", !dead && !done ? Optional.ofNullable(find(s.key(), st)).map(Entry::doWhat).orElse(null) : null);
                list.add(m);
            }
            Map<String, Object> sm = new LinkedHashMap<>();
            sm.put("key", s.key()); sm.put("name", s.name()); sm.put("route", s.route());
            sm.put("roles", s.roles().stream().map(c -> rn.getOrDefault(c, c)).toList());
            sm.put("hint", s.hint());
            sm.put("docs", list);
            sm.put("state", !any ? (OPTIONAL.contains(s.key()) && !s.key().equals(kind) ? "skip" : "todo") : active ? "current" : allDone ? "done" : "stop");
            if (currentKey == null && active) currentKey = s.key();
            out.add(sm);
        }
        // 组装链路多一个「成品入库」环节：工单检验合格后，要仓库办完入库才算走完
        if (stages == ASSEMBLY) {
            List<Map<String, Object>> fgDocs = new ArrayList<>();
            for (Map<String, Object> row : jdbc.queryForList("SELECT id, receipt_no AS no FROM asm_fg_receipt WHERE deleted=0 AND order_id IN (" + ids(docs.get("ASM")) + ") ORDER BY id")) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", row.get("id")); m.put("no", row.get("no")); m.put("status", "RECEIVED"); m.put("self", false); m.put("action", null);
                fgDocs.add(m);
            }
            boolean waiting = false, closed = false;
            for (Long a : docs.get("ASM")) {
                List<Map<String, Object>> r = jdbc.queryForList("SELECT status FROM asm_order WHERE id=" + a + " AND deleted=0");
                if (r.isEmpty()) continue;
                String st = String.valueOf(r.get(0).get("status"));
                if ("COMPLETED".equals(st)) waiting = true; else if ("CLOSED".equals(st)) closed = true;
            }
            Map<String, Object> sm = new LinkedHashMap<>();
            sm.put("key", "FG"); sm.put("name", "成品入库"); sm.put("route", "/assembly/fg-receipts");
            sm.put("roles", List.of(rn.getOrDefault("WAREHOUSE_KEEPER", "仓库保管员")));
            sm.put("hint", "成品检验合格后，仓库在「成品入库」页（或工单详情）办理入库，成品库存才增加");
            sm.put("docs", fgDocs);
            sm.put("state", waiting ? "current" : closed ? "done" : "todo");
            if (waiting && currentKey == null) currentKey = "FG";
            out.add(sm);
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("kind", kind);
        r.put("stages", out);
        // 本单据自己的指引
        for (Map<String, Object> sm : out) {
            @SuppressWarnings("unchecked") List<Map<String, Object>> list = (List<Map<String, Object>>) sm.get("docs");
            for (Map<String, Object> d : list) if (Boolean.TRUE.equals(d.get("self"))) {
                r.put("self", d);
                r.put("guide", view(find(kind, String.valueOf(d.get("status"))), rn));
            }
        }
        // 整条链路接下来该谁：第一个未完成的环节；没有进行中的环节时，指出下一个还没开始的环节
        String nextKey = currentKey;
        if (nextKey == null) for (Map<String, Object> sm : out) if ("todo".equals(sm.get("state")) && !OPTIONAL.contains(String.valueOf(sm.get("key")))) { nextKey = String.valueOf(sm.get("key")); break; }
        r.put("nextStage", nextKey);
        return r;
    }

    // ------------------------------------------------------------------ 待我办理

    /** 审批以外、需要本人动手办理的单据：按目录里标了 todo 的状态和本人角色匹配 */
    public List<Map<String, Object>> actions(LoginUser u) {
        boolean admin = u.getRoles().contains("ADMIN");
        List<Map<String, Object>> out = new ArrayList<>();
        Map<String, String> rn = roleNames();
        for (Entry x : CATALOG) {
            if (!x.todo() || x.roles().isEmpty() || !TABLE.containsKey(x.kind())) continue;
            if (!admin && x.roles().stream().noneMatch(u.getRoles()::contains)) continue;
            String[] tc = TABLE.get(x.kind()).split(":");
            String in = x.statuses().stream().map(s -> "'" + s + "'").collect(Collectors.joining(","));
            try {
                for (Map<String, Object> row : jdbc.queryForList("SELECT id, " + tc[1] + " AS no, status, TIMESTAMPDIFF(MINUTE, created_at, NOW()) AS wait FROM " + tc[0]
                        + " WHERE deleted=0 AND status IN (" + in + ") ORDER BY id DESC LIMIT 30")) {
                    Map<String, Object> m = new LinkedHashMap<>(row);
                    m.put("kind", x.kind()); m.put("stage", x.stage()); m.put("doWhat", x.doWhat()); m.put("then", x.then()); m.put("route", x.route());
                    m.put("roles", x.roles().stream().map(c -> rn.getOrDefault(c, c)).toList());
                    out.add(m);
                }
            } catch (Exception ignore) { /* 某张表缺列时跳过该项，不影响其他 */ }
        }
        out.sort((a, b) -> Long.compare(((Number) b.getOrDefault("wait", 0)).longValue(), ((Number) a.getOrDefault("wait", 0)).longValue()));
        return out;
    }

    // ------------------------------------------------------------------ 交接通知

    /** 单据流转到需要另一个部门办理的状态时，通知该部门的人；任何异常都不影响业务 */
    public void handoff(String kind, Long id, String no, String status, String excludeUser) {
        handoff(kind, id, no, status, excludeUser, null);
    }

    /** onlyRoles 不为空时只通知这些角色（同一状态下对象随单据内容而变时用，如不合格品按处置方式分给采购或仓库） */
    public void handoff(String kind, Long id, String no, String status, String excludeUser, List<String> onlyRoles) {
        try {
            Entry x = find(kind, status);
            if (x == null || x.roles().isEmpty()) return;
            Set<String> ex = excludeUser == null ? Set.of() : Set.of(excludeUser);
            String title = "轮到你办理：" + x.stage() + " " + no;
            String body = x.doWhat() + "。办完之后：" + x.then();
            List<String> targets = onlyRoles != null ? onlyRoles : x.roles();
            boolean hasStaff = targets.stream().anyMatch(r -> !r.endsWith("_MANAGER"));
            for (String role : targets) {
                if (hasStaff && role.endsWith("_MANAGER")) continue; // 先通知经办人，主管不重复打扰
                messages.sendToRole(role, ex, "INFO", title, body, MSG_TYPE.get(kind), id, no);
            }
        } catch (Exception ignore) { /* 通知失败不影响单据流转 */ }
    }
}
