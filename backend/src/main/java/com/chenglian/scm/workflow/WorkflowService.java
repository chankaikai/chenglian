package com.chenglian.scm.workflow;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chenglian.scm.common.BizException;
import com.chenglian.scm.message.MessageService;
import com.chenglian.scm.message.SysMessageMapper;
import com.chenglian.scm.security.LoginUser;
import com.chenglian.scm.system.entity.SysRole;
import com.chenglian.scm.system.mapper.SysRoleMapper;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Value;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 通用审批引擎。
 * 规则：节点按顺序审批；发起人不能审批自己提交的单据；驳回必须填写原因；
 * 同一角色在同一轮只出现一次；系统管理员可代审，但实际审批人会被记录。
 */
@Service
@RequiredArgsConstructor
public class WorkflowService {

    private final ApprovalStepMapper mapper;
    private final ApplicationContext ctx;
    private final MessageService messages;
    private final SysMessageMapper msgMapper;
    private final SysRoleMapper roleMapper;
    private final WfRemindMapper remindMapper;

    @Value("${scm.sla.hours:24}")
    private long slaHours;

    /** 发起一轮审批 */
    @Transactional
    public void start(String docType, Long docId, String docNo, List<StepDef> defs, String submitter) {
        if (defs == null || defs.isEmpty()) {
            throw new BizException("未配置审批节点，无法提交");
        }
        Integer maxRound = mapper.selectList(new LambdaQueryWrapper<ApprovalStep>()
                        .eq(ApprovalStep::getDocType, docType).eq(ApprovalStep::getDocId, docId))
                .stream().map(ApprovalStep::getRoundNo).max(Integer::compare).orElse(0);
        Set<String> seen = new HashSet<>();
        // 发起人本人就具备某个节点的角色（比如计划主管自己提交申请）：这一节点自动通过，不再要他本人审批，
        // 否则「发起人不能审批自己的单据」会让流程卡死。比他更高一级的节点照常走。
        LoginUser me = currentIfSubmitter(submitter);
        Set<String> mine = me == null ? Set.of() : new HashSet<>(me.getRoles());
        // 提交前先确认每个需要审批的角色下至少有一个启用的账号，否则单据会一直停在那一步没人能处理
        Set<String> checked = new HashSet<>();
        for (StepDef d : defs) {
            if (mine.contains(d.roleCode()) || !checked.add(d.roleCode())) continue;
            List<String> who = new ArrayList<>(msgMapper.usernamesOfRole(d.roleCode()));
            who.remove(submitter);
            if (who.isEmpty()) {
                SysRole r = roleMapper.selectOne(new LambdaQueryWrapper<SysRole>().eq(SysRole::getCode, d.roleCode()).last("LIMIT 1"));
                throw new BizException("审批节点「" + d.nodeName() + "」需要「" + (r == null ? d.roleCode() : r.getName())
                        + "」处理，但系统里还没有启用的该角色账号。请先到「用户管理」配置好审批人再提交");
            }
        }
        int seq = 0;
        boolean pendingSet = false;
        ApprovalStep last = null;
        for (StepDef d : defs) {
            if (!seen.add(d.roleCode())) {
                continue;
            }
            seq++;
            ApprovalStep s = new ApprovalStep();
            s.setDocType(docType);
            s.setDocId(docId);
            s.setDocNo(docNo);
            s.setRoundNo(maxRound + 1);
            s.setSeq(seq);
            s.setNodeName(d.nodeName());
            s.setRoleCode(d.roleCode());
            s.setReason(d.reason());
            s.setSubmitter(submitter);
            s.setCreatedAt(LocalDateTime.now());
            if (mine.contains(d.roleCode())) {
                s.setStatus("APPROVED");
                s.setApprover(submitter);
                s.setApproverName(me.getRealName());
                s.setComment("发起人本人即为该节点角色，无需再次审批，自动通过");
                s.setActedAt(LocalDateTime.now());
                mapper.insert(s);
            } else {
                s.setStatus(pendingSet ? "WAITING" : "PENDING");
                mapper.insert(s);
                if (!pendingSet) {
                    notifyPending(s);
                    pendingSet = true;
                }
            }
            last = s;
        }
        if (!pendingSet && last != null) {   // 所有节点都是发起人自己的角色：直接视为审批通过
            handlerOf(docType).onApproved(docId);
            notifyResult(last, true, null);
        }
    }

    private static LoginUser currentIfSubmitter(String submitter) {
        try {
            LoginUser u = com.chenglian.scm.security.CurrentUser.get();
            return u.getUsername().equals(submitter) ? u : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** 轮到某个节点时，通知该角色下的所有人（发起人除外） */
    private void notifyPending(ApprovalStep s) {
        messages.sendToRole(s.getRoleCode(), Set.of(s.getSubmitter() == null ? "" : s.getSubmitter()), "INFO",
                "待你审批：" + MessageService.docName(s.getDocType()) + " " + s.getDocNo(),
                "节点「" + s.getNodeName() + "」" + (s.getReason() == null ? "" : "，触发条件：" + s.getReason()),
                s.getDocType(), s.getDocId(), s.getDocNo());
    }

    private void notifyResult(ApprovalStep s, boolean ok, String comment) {
        messages.send(s.getSubmitter(), ok ? "INFO" : "WARN",
                (ok ? "已通过：" : "被驳回：") + MessageService.docName(s.getDocType()) + " " + s.getDocNo(),
                ok ? "所有审批节点已通过" : "「" + s.getNodeName() + "」驳回，原因：" + comment,
                s.getDocType(), s.getDocId(), s.getDocNo());
    }

    /** 审批操作：同意或驳回 */
    @Transactional
    public void act(Long stepId, boolean approve, String comment, LoginUser user) {
        ApprovalStep step = mapper.selectById(stepId);
        if (step == null) {
            throw new BizException(404, "审批任务不存在");
        }
        if (!"PENDING".equals(step.getStatus())) {
            throw new BizException("该审批任务已处理，请刷新后查看");
        }
        boolean admin = user.getRoles().contains("ADMIN");
        boolean roleOk = step.getAssignee() != null && !step.getAssignee().isBlank()
                ? step.getAssignee().equals(user.getUsername()) || admin                       // 已转交：只有指定的人（或管理员）能处理
                : user.getRoles().contains(step.getRoleCode()) || admin || escalatedRoleOk(step, user);
        if (!roleOk) {
            throw new BizException(403, "当前节点需要「" + step.getNodeName() + "」处理，你没有此权限");
        }
        if (user.getUsername().equals(step.getSubmitter())) {
            throw new BizException("发起人不能审批自己提交的单据，请交由其他人处理");
        }
        if (!approve && (comment == null || comment.isBlank())) {
            throw new BizException("请填写驳回原因，方便对方修改");
        }
        step.setApprover(user.getUsername());
        step.setApproverName(user.getRealName());
        step.setComment(comment);
        step.setActedAt(LocalDateTime.now());
        step.setStatus(approve ? "APPROVED" : "REJECTED");
        // 条件更新：两个人同时点同意/驳回时，只有第一个生效，避免同一节点被处理两次
        int hit = mapper.update(step, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<ApprovalStep>()
                .eq(ApprovalStep::getId, step.getId()).eq(ApprovalStep::getStatus, "PENDING"));
        if (hit == 0) {
            throw new BizException("该审批任务刚刚已被其他人处理，请刷新后查看");
        }

        DocApprovalHandler handler = handlerOf(step.getDocType());
        if (!approve) {
            skipRemaining(step);
            handler.onRejected(step.getDocId(), comment);
            notifyResult(step, false, comment);
            return;
        }
        ApprovalStep next = mapper.selectOne(new LambdaQueryWrapper<ApprovalStep>()
                .eq(ApprovalStep::getDocType, step.getDocType()).eq(ApprovalStep::getDocId, step.getDocId())
                .eq(ApprovalStep::getRoundNo, step.getRoundNo()).eq(ApprovalStep::getStatus, "WAITING")
                .orderByAsc(ApprovalStep::getSeq).last("LIMIT 1"));
        if (next == null) {
            handler.onApproved(step.getDocId());
            notifyResult(step, true, null);
        } else {
            next.setStatus("PENDING");
            mapper.updateById(next);
            notifyPending(next);
        }
    }

    /** 单据被撤回/作废时，结束尚未处理的步骤 */
    @Transactional
    public void cancelOpen(String docType, Long docId) {
        List<ApprovalStep> open = mapper.selectList(new LambdaQueryWrapper<ApprovalStep>()
                .eq(ApprovalStep::getDocType, docType).eq(ApprovalStep::getDocId, docId)
                .in(ApprovalStep::getStatus, "PENDING", "WAITING"));
        open.forEach(s -> {
            s.setStatus("SKIPPED");
            mapper.updateById(s);
        });
    }

    public List<ApprovalStep> history(String docType, Long docId) {
        return mapper.selectList(new LambdaQueryWrapper<ApprovalStep>()
                .eq(ApprovalStep::getDocType, docType).eq(ApprovalStep::getDocId, docId)
                .orderByAsc(ApprovalStep::getRoundNo).orderByAsc(ApprovalStep::getSeq));
    }

    /** 我的待办：角色匹配且不是自己发起的 */
    public List<ApprovalStep> todo(LoginUser u) {
        LambdaQueryWrapper<ApprovalStep> w = new LambdaQueryWrapper<ApprovalStep>()
                .eq(ApprovalStep::getStatus, "PENDING")
                .ne(ApprovalStep::getSubmitter, u.getUsername())
                .orderByAsc(ApprovalStep::getCreatedAt);
        if (!u.getRoles().contains("ADMIN")) {
            // 转给我的 + 没转交且角色匹配的
            w.and(x -> x.eq(ApprovalStep::getAssignee, u.getUsername())
                    .or(y -> {
                        y.and(z -> z.isNull(ApprovalStep::getAssignee).or().eq(ApprovalStep::getAssignee, ""));
                        if (!u.getRoles().isEmpty()) y.in(ApprovalStep::getRoleCode, u.getRoles()); else y.apply("1=0");
                    }));
        }
        List<ApprovalStep> list = new ArrayList<>(mapper.selectList(w));
        // 超时升级后，上一级角色也能越级处理
        Set<Long> have = list.stream().map(ApprovalStep::getId).collect(Collectors.toSet());
        for (WfRemind r : remindMapper.selectList(new LambdaQueryWrapper<WfRemind>().ge(WfRemind::getLevel, 2))) {
            if (have.contains(r.getStepId())) continue;
            ApprovalStep s = mapper.selectById(r.getStepId());
            if (s != null && "PENDING".equals(s.getStatus()) && !u.getUsername().equals(s.getSubmitter())
                    && (s.getAssignee() == null || s.getAssignee().isBlank()) && escalatedRoleOk(s, u)) list.add(s);
        }
        return list;
    }

    /** 超时升级后的越级处理：节点已被升级提醒（级别 2），上一级角色可以直接处理 */
    private boolean escalatedRoleOk(ApprovalStep s, LoginUser u) {
        WfRemind r = remindMapper.selectById(s.getId());
        if (r == null || r.getLevel() == null || r.getLevel() < 2) return false;
        return u.getRoles().contains("ADMIN");
    }

    /** 同一角色下可以转交的同事（不含自己和发起人） */
    public List<Map<String, String>> transferCandidates(Long stepId, LoginUser me) {
        ApprovalStep s = mapper.selectById(stepId);
        if (s == null) throw new BizException(404, "审批任务不存在");
        List<Map<String, String>> out = new ArrayList<>();
        for (String name : msgMapper.usernamesOfRole(s.getRoleCode())) {
            if (name.equals(me.getUsername()) || name.equals(s.getSubmitter())) continue;
            out.add(Map.of("username", name));
        }
        return out;
    }

    /** 转交：把待处理的节点交给同角色的另一位同事（出差、请假、回避时用） */
    @Transactional
    public void transfer(Long stepId, String to, String comment, LoginUser me) {
        ApprovalStep s = mapper.selectById(stepId);
        if (s == null) throw new BizException(404, "审批任务不存在");
        if (!"PENDING".equals(s.getStatus())) throw new BizException("该审批任务已处理，不能转交");
        boolean mineNow = s.getAssignee() != null && !s.getAssignee().isBlank()
                ? s.getAssignee().equals(me.getUsername()) : me.getRoles().contains(s.getRoleCode());
        if (!mineNow && !me.getRoles().contains("ADMIN")) throw new BizException(403, "这个节点现在不归你处理，不能转交");
        if (to == null || to.isBlank() || to.equals(me.getUsername())) throw new BizException("请选择要转交的同事");
        if (to.equals(s.getSubmitter())) throw new BizException("不能转交给发起人本人");
        if (!msgMapper.usernamesOfRole(s.getRoleCode()).contains(to)) throw new BizException("只能转交给同样具有「" + s.getNodeName() + "」权限的同事");
        s.setAssignee(to);
        s.setReason((s.getReason() == null ? "" : s.getReason() + "；") + "「" + me.getRealName() + "」已转交给「" + to + "」" + (comment == null || comment.isBlank() ? "" : "（" + comment + "）"));
        mapper.updateById(s);
        messages.send(to, "INFO", "待你审批（转交）：" + MessageService.docName(s.getDocType()) + " " + s.getDocNo(),
                me.getRealName() + " 把节点「" + s.getNodeName() + "」转交给你" + (comment == null || comment.isBlank() ? "" : "：" + comment),
                s.getDocType(), s.getDocId(), s.getDocNo());
    }

    /** 发起人撤回：还没有人真正审批过时，可以把单据撤回修改后重新提交 */
    @Transactional
    public void withdraw(String docType, Long docId, LoginUser me) {
        List<ApprovalStep> round = mapper.selectList(new LambdaQueryWrapper<ApprovalStep>()
                .eq(ApprovalStep::getDocType, docType).eq(ApprovalStep::getDocId, docId)
                .eq(ApprovalStep::getStatus, "PENDING"));
        if (round.isEmpty()) throw new BizException("这张单据当前不在审批中，无法撤回");
        ApprovalStep cur = round.get(0);
        if (!me.getUsername().equals(cur.getSubmitter()) && !me.getRoles().contains("ADMIN")) throw new BizException(403, "只有发起人可以撤回");
        // 本轮只要有人真正审批过（不含「发起人自己角色自动通过」的节点），就不能撤回
        long real = mapper.selectCount(new LambdaQueryWrapper<ApprovalStep>()
                .eq(ApprovalStep::getDocType, docType).eq(ApprovalStep::getDocId, docId).eq(ApprovalStep::getRoundNo, cur.getRoundNo())
                .eq(ApprovalStep::getStatus, "APPROVED").ne(ApprovalStep::getApprover, cur.getSubmitter()));
        if (real > 0) throw new BizException("已经有审批人处理过，不能撤回，请联系当前审批人驳回");
        cancelOpen(docType, docId);
        handlerOf(docType).onRejected(docId, "发起人已撤回，可修改后重新提交");
    }

    /** 待办视图：带等待时长、截止时间和紧急分组，按「已超时→今日→即将超时→普通」排序 */
    public List<TodoView> todoViews(LoginUser u) {
        LocalDateTime now = LocalDateTime.now();
        List<TodoView> out = new ArrayList<>();
        for (ApprovalStep s : todo(u)) {
            TodoView v = new TodoView();
            BeanUtils.copyProperties(s, v);
            LocalDateTime at = pendingAt(s);
            v.setPendingAt(at);
            v.setDueAt(at.plusHours(slaHours));
            v.setWaitMinutes(Duration.between(at, now).toMinutes());
            v.setUrgency(urgency(v.getDueAt(), now));
            v.setDocName(MessageService.docName(s.getDocType()));
            out.add(v);
        }
        List<String> order = List.of("OVERDUE", "TODAY", "SOON", "NORMAL");
        out.sort(Comparator.comparingInt((TodoView v) -> order.indexOf(v.getUrgency())).thenComparing(TodoView::getDueAt));
        return out;
    }

    static String urgency(LocalDateTime due, LocalDateTime now) {
        if (now.isAfter(due)) {
            return "OVERDUE";
        }
        if (due.toLocalDate().equals(now.toLocalDate())) {
            return "TODAY";
        }
        return Duration.between(now, due).toHours() <= 4 ? "SOON" : "NORMAL";
    }

    /** 该节点开始等待处理的时间：第一个节点是提交时间，之后是上一节点的处理时间 */
    public LocalDateTime pendingAt(ApprovalStep s) {
        if (s.getSeq() != null && s.getSeq() > 1) {
            ApprovalStep prev = mapper.selectOne(new LambdaQueryWrapper<ApprovalStep>()
                    .eq(ApprovalStep::getDocType, s.getDocType()).eq(ApprovalStep::getDocId, s.getDocId())
                    .eq(ApprovalStep::getRoundNo, s.getRoundNo()).eq(ApprovalStep::getSeq, s.getSeq() - 1));
            if (prev != null && prev.getActedAt() != null) {
                return prev.getActedAt();
            }
        }
        return s.getCreatedAt();
    }

    /** 单据详情顶部提示条：当前卡在哪个节点、谁该处理、已等多久 */
    public Map<String, Object> pendingInfo(String docType, Long docId) {
        ApprovalStep s = mapper.selectOne(new LambdaQueryWrapper<ApprovalStep>()
                .eq(ApprovalStep::getDocType, docType).eq(ApprovalStep::getDocId, docId)
                .eq(ApprovalStep::getStatus, "PENDING").orderByDesc(ApprovalStep::getRoundNo).last("LIMIT 1"));
        if (s == null) {
            return null;
        }
        SysRole role = roleMapper.selectOne(new LambdaQueryWrapper<SysRole>().eq(SysRole::getCode, s.getRoleCode()));
        LocalDateTime at = pendingAt(s);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("nodeName", s.getNodeName());
        m.put("roleName", role == null ? s.getRoleCode() : role.getName());
        m.put("assignees", s.getAssignee() != null && !s.getAssignee().isBlank() ? List.of(s.getAssignee() + "（已转交）") : msgMapper.namesOfRole(s.getRoleCode()));
        m.put("submitter", s.getSubmitter());
        m.put("pendingAt", at);
        m.put("waitMinutes", Duration.between(at, LocalDateTime.now()).toMinutes());
        m.put("overdue", Duration.between(at, LocalDateTime.now()).toHours() >= slaHours);
        return m;
    }

    /** 按单据类型统计我的待办数，侧边栏各级菜单据此显示角标 */
    public Map<String, Long> todoBreakdown(LoginUser u) {
        Map<String, Long> m = new LinkedHashMap<>();
        for (ApprovalStep s : todo(u)) m.merge(s.getDocType(), 1L, Long::sum);
        return m;
    }

    public long todoCount(LoginUser u) {
        return todo(u).size();
    }

    public List<ApprovalStep> done(LoginUser u) {
        return mapper.selectList(new LambdaQueryWrapper<ApprovalStep>()
                .eq(ApprovalStep::getApprover, u.getUsername())
                .orderByDesc(ApprovalStep::getActedAt).last("LIMIT 100"));
    }

    private void skipRemaining(ApprovalStep step) {
        List<ApprovalStep> rest = mapper.selectList(new LambdaQueryWrapper<ApprovalStep>()
                .eq(ApprovalStep::getDocType, step.getDocType()).eq(ApprovalStep::getDocId, step.getDocId())
                .eq(ApprovalStep::getRoundNo, step.getRoundNo()).eq(ApprovalStep::getStatus, "WAITING"));
        new ArrayList<>(rest).forEach(s -> {
            s.setStatus("SKIPPED");
            mapper.updateById(s);
        });
    }

    private DocApprovalHandler handlerOf(String docType) {
        return ctx.getBeansOfType(DocApprovalHandler.class).values().stream()
                .filter(h -> h.docType().equals(docType)).findFirst()
                .orElseThrow(() -> new BizException(500, "未找到单据类型 " + docType + " 的审批处理器"));
    }
}
