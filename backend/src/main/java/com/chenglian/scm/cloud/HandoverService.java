package com.chenglian.scm.cloud;

import com.chenglian.scm.chat.ChatGroups;
import com.chenglian.scm.chat.ChatService;
import com.chenglian.scm.chat.SessionUser;
import com.chenglian.scm.message.MessageService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 离职交接与部门文件。
 * 谁来接管：员工离职 → 同部门主管；没有则其上级经理；再没有则总经理/管理员。主管离职 → 管辖他的经理；经理离职 → 总经理/管理员。
 * 有权处理的人（含上级链）都能查看离职者云空间、把文件转存到自己的云上云或「部门文件」、并彻底释放该空间。
 * 「部门文件」用负数的 user_id 存放（-部门ID），与个人网盘共用同一套表，因此同样按 SHA-256 去重。
 */
@Service
public class HandoverService {

    private final JdbcTemplate db;
    private final ChatService files;
    private final ChatGroups groups;
    private final CloudService cloud;
    private final MessageService messages;

    public HandoverService(JdbcTemplate db, ChatService files, ChatGroups groups, CloudService cloud, MessageService messages) {
        this.db = db;
        this.files = files;
        this.groups = groups;
        this.cloud = cloud;
        this.messages = messages;
    }

    private record P(long id, String username, String realName, String empNo, Long deptId, Set<String> roles, boolean active) {}

    private List<P> people(String where, Object... args) {
        Map<Long, P> m = new LinkedHashMap<>();
        for (Map<String, Object> r : db.queryForList("SELECT u.id,u.username,u.real_name,u.emp_no,u.dept_id,u.status,u.exit_state,r.code FROM sys_user u LEFT JOIN sys_user_role ur ON ur.user_id=u.id LEFT JOIN sys_role r ON r.id=ur.role_id WHERE u.deleted=0 AND " + where + " ORDER BY u.id", args)) {
            long id = ((Number) r.get("id")).longValue();
            P p = m.computeIfAbsent(id, k -> new P(id, String.valueOf(r.get("username")), String.valueOf(r.get("real_name")), r.get("emp_no") == null ? "" : String.valueOf(r.get("emp_no")),
                    r.get("dept_id") == null ? null : ((Number) r.get("dept_id")).longValue(), new HashSet<>(), ((Number) r.get("status")).intValue() == 1 && r.get("exit_state") == null));
            if (r.get("code") != null) p.roles().add(String.valueOf(r.get("code")));
        }
        return new ArrayList<>(m.values());
    }

    private static int tier(P p) { return ChatGroups.tierOf(p.roles()); }

    /** 对离职者 dep：返回 {直接负责人, 全部有权处理的人} */
    private List<Set<Long>> responsible(P dep, List<P> activePeople) {
        int dt = tier(dep);
        Set<Long> direct = new LinkedHashSet<>(), all = new LinkedHashSet<>();
        List<P> sameDeptHigher = new ArrayList<>();
        for (P p : activePeople) if (p.id() != dep.id() && dep.deptId() != null && dep.deptId().equals(p.deptId()) && tier(p) > dt && tier(p) < 4) sameDeptHigher.add(p);
        Set<String> roleSet = new HashSet<>(dep.roles());
        for (P p : activePeople) if (p.deptId() != null && p.deptId().equals(dep.deptId()) && tier(p) == 2) roleSet.addAll(p.roles());
        List<P> directors = new ArrayList<>();
        if (dt < 3) for (P p : activePeople) {
            if (tier(p) != 3) continue;
            for (String r : p.roles()) if (ChatGroups.SUPERVISEES.getOrDefault(r, List.of()).stream().anyMatch(roleSet::contains)) { directors.add(p); break; }
        }
        List<P> top = new ArrayList<>();
        for (P p : activePeople) if (p.id() != dep.id() && tier(p) >= 4) top.add(p);
        if (dt == 1) sameDeptHigher.forEach(p -> direct.add(p.id()));
        else if (dt == 2) directors.forEach(p -> direct.add(p.id()));
        if (direct.isEmpty()) directors.forEach(p -> direct.add(p.id()));
        if (direct.isEmpty()) top.forEach(p -> direct.add(p.id()));
        sameDeptHigher.forEach(p -> all.add(p.id()));
        directors.forEach(p -> all.add(p.id()));
        top.forEach(p -> all.add(p.id()));
        return List.of(direct, all);
    }

    /** 离职/开除/调动审批用：某人的直接负责人（同部门更高一级，没有则上级经理、再没有则总经理/管理员）。 */
    public Set<Long> directResponsible(long userId) {
        List<P> r = people("u.id=?", userId);
        if (r.isEmpty()) return Set.of();
        return responsible(r.get(0), people("u.status=1")).get(0);
    }

    private P departed(long userId) {
        List<P> r = people("u.id=?", userId);
        if (r.isEmpty()) throw new IllegalArgumentException("用户不存在");
        if (r.get(0).active()) throw new IllegalArgumentException("该用户仍在职，不能接管其云空间");
        return r.get(0);
    }

    private void mustSupervise(SessionUser me, P target) {
        if (!responsible(target, people("u.status=1")).get(1).contains(me.id())) throw new AccessDeniedException("你无权查看该用户的云空间");
    }

    // ---------------------------------------------------------------- 主管查看在职下属云空间（只读）
    /** 我有权查看的在职用户（下属）及其云空间用量。 */
    public List<Map<String, Object>> supervised(SessionUser me) {
        List<P> act = people("u.status=1");
        Map<Long, String> depts = new HashMap<>();
        for (Map<String, Object> d : db.queryForList("SELECT id,name FROM sys_dept")) depts.put(((Number) d.get("id")).longValue(), String.valueOf(d.get("name")));
        List<Map<String, Object>> out = new ArrayList<>();
        for (P u : act) {
            if (u.id() == me.id() || !responsible(u, act).get(1).contains(me.id())) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", u.id()); m.put("realName", u.realName()); m.put("empNo", u.empNo()); m.put("deptName", u.deptId() == null ? "" : depts.getOrDefault(u.deptId(), ""));
            m.put("tier", ChatGroups.tierName(tier(u)));
            m.put("used", cloud.usedOf(u.id()));
            m.put("fileCount", db.queryForObject("SELECT COUNT(*) FROM cloud_file WHERE user_id=? AND (folder_id IS NULL OR folder_id<>-1)", Integer.class, u.id()));
            out.add(m);
        }
        return out;
    }

    public Map<String, Object> browseSupervised(SessionUser me, long userId, Long folderId) {
        List<P> r = people("u.id=?", userId);
        if (r.isEmpty() || !r.get(0).active()) throw new IllegalArgumentException("用户不存在或已离职（离职用户请到「待交接」处理）");
        mustSupervise(me, r.get(0));
        db.update("INSERT INTO cloud_view_log(viewer_id,owner_id,folder_id) VALUES(?,?,?)", me.id(), userId, folderId);
        return browse(userId, folderId);
    }

    private void mustHandle(SessionUser me, P dep) {
        List<P> act = people("u.status=1");
        if (!responsible(dep, act).get(1).contains(me.id())) throw new AccessDeniedException("你无权处理该离职用户的文件");
    }

    // ---------------------------------------------------------------- 待交接列表
    public Map<String, Object> pending(SessionUser me) {
        List<P> act = people("u.status=1");
        List<Map<String, Object>> out = new ArrayList<>();
        // 已提出离职/被开除、手续还没办结的人（exit_state 为 PENDING / LEFT）也在这里，上级和管理员可以提前处理他们的云空间
        for (Map<String, Object> q : db.queryForList("SELECT u.id user_id, u.updated_at since, NULL deadline FROM sys_user u WHERE u.exit_state IN ('PENDING','LEFT') AND u.deleted=0")) {
            long uid = ((Number) q.get("user_id")).longValue();
            List<P> d = people("u.id=?", uid);
            if (d.isEmpty()) continue;
            P dep = d.get(0);
            List<Set<Long>> resp = responsible(dep, act);
            if (!resp.get(1).contains(me.id())) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("userId", uid); row.put("realName", dep.realName()); row.put("empNo", dep.empNo());
            row.put("deptName", dep.deptId() == null ? "" : db.queryForList("SELECT name FROM sys_dept WHERE id=?", String.class, dep.deptId()).stream().findFirst().orElse(""));
            row.put("tierName", ChatGroups.tierName(tier(dep)));
            row.put("direct", resp.get(0).contains(me.id()));
            row.put("fileCount", db.queryForObject("SELECT COUNT(*) FROM cloud_file WHERE user_id=?", Integer.class, uid));
            row.put("usedBytes", db.queryForObject("SELECT COALESCE(SUM(size_bytes),0) FROM cloud_file WHERE user_id=?", Long.class, uid));
            row.put("since", q.get("since"));
            row.put("deadline", null);
            row.put("exiting", true);
            out.add(row);
        }
        for (Map<String, Object> q : db.queryForList("SELECT q.user_id,q.since,DATE_ADD(q.since, INTERVAL " + CloudService.AUTO_RELEASE_DAYS + " DAY) deadline FROM cloud_release_queue q WHERE q.user_id>0 ORDER BY q.since")) {
            long uid = ((Number) q.get("user_id")).longValue();
            List<P> d = people("u.id=?", uid);
            if (d.isEmpty() || d.get(0).active()) continue;
            P dep = d.get(0);
            List<Set<Long>> resp = responsible(dep, act);
            if (!resp.get(1).contains(me.id())) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("userId", uid); row.put("realName", dep.realName()); row.put("empNo", dep.empNo());
            row.put("deptName", dep.deptId() == null ? "" : db.queryForList("SELECT name FROM sys_dept WHERE id=?", String.class, dep.deptId()).stream().findFirst().orElse(""));
            row.put("tierName", ChatGroups.tierName(tier(dep)));
            row.put("direct", resp.get(0).contains(me.id()));
            row.put("fileCount", db.queryForObject("SELECT COUNT(*) FROM cloud_file WHERE user_id=?", Integer.class, uid));
            row.put("usedBytes", db.queryForObject("SELECT COALESCE(SUM(size_bytes),0) FROM cloud_file WHERE user_id=?", Long.class, uid));
            row.put("since", q.get("since"));
            row.put("deadline", q.get("deadline"));
            out.add(row);
        }
        return Map.of("items", out, "days", CloudService.AUTO_RELEASE_DAYS);
    }

    // ---------------------------------------------------------------- 浏览（离职者空间或部门文件）
    private Map<String, Object> browse(long owner, Long folderId) {
        if (folderId != null && db.queryForObject("SELECT COUNT(*) FROM cloud_folder WHERE id=? AND user_id=?", Integer.class, folderId, owner) == 0) throw new IllegalArgumentException("文件夹不存在");
        List<Map<String, Object>> crumbs = new ArrayList<>();
        Long cur = folderId;
        while (cur != null && crumbs.size() < 20) {
            Map<String, Object> f = db.queryForMap("SELECT id,parent_id,name FROM cloud_folder WHERE id=? AND user_id=?", cur, owner);
            crumbs.add(0, Map.of("id", f.get("id"), "name", f.get("name")));
            cur = f.get("parent_id") == null ? null : ((Number) f.get("parent_id")).longValue();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("breadcrumb", crumbs);
        out.put("folders", db.queryForList("SELECT id,name,created_at createdAt FROM cloud_folder WHERE user_id=? AND parent_id <=> ? ORDER BY name", owner, folderId));
        out.put("items", db.queryForList("SELECT id,folder_id folderId,name,ext,size_bytes size,created_at createdAt FROM cloud_file WHERE user_id=? AND folder_id <=> ? ORDER BY id DESC LIMIT 500", owner, folderId));
        return out;
    }

    public Map<String, Object> browseDeparted(SessionUser me, long userId, Long folderId) {
        mustHandle(me, departed(userId));
        return browse(userId, folderId);
    }

    private long myDept(SessionUser me) {
        List<Long> d = db.queryForList("SELECT dept_id FROM sys_user WHERE id=?", Long.class, me.id());
        if (d.isEmpty() || d.get(0) == null) throw new IllegalArgumentException("你还没有所属部门，没有部门文件");
        return d.get(0);
    }

    public Map<String, Object> deptFiles(SessionUser me, Long folderId) {
        long dept = myDept(me);
        Map<String, Object> out = new LinkedHashMap<>(browse(-dept, folderId));
        out.put("deptName", db.queryForList("SELECT name FROM sys_dept WHERE id=?", String.class, dept).stream().findFirst().orElse("部门"));
        out.put("canManage", groups.tier(me.id()) >= 2);
        return out;
    }

    @Transactional
    public Map<String, Object> deptDelete(SessionUser me, List<Long> fileIds, List<Long> folderIds) {
        long dept = myDept(me);
        if (groups.tier(me.id()) < 2) throw new AccessDeniedException("只有主管及以上可以删除部门文件");
        long owner = -dept;
        Set<Long> allFolders = new LinkedHashSet<>();
        for (Long f : folderIds) collectFolders(owner, f, allFolders);
        Set<Long> allFiles = new LinkedHashSet<>(fileIds);
        for (Long fo : allFolders) allFiles.addAll(db.queryForList("SELECT id FROM cloud_file WHERE user_id=? AND folder_id=?", Long.class, owner, fo));
        int n = 0;
        for (Long id : allFiles) {
            List<Long> cf = db.queryForList("SELECT chat_file_id FROM cloud_file WHERE id=? AND user_id=?", Long.class, id, owner);
            if (cf.isEmpty()) continue;
            db.update("DELETE FROM cloud_file WHERE id=? AND user_id=?", id, owner);
            files.releaseFile(cf.get(0));
            n++;
        }
        for (Long fo : allFolders) db.update("DELETE FROM cloud_folder WHERE id=? AND user_id=?", fo, owner);
        return Map.of("files", n, "folders", allFolders.size());
    }

    private void collectFolders(long owner, long root, Set<Long> out) {
        if (db.queryForObject("SELECT COUNT(*) FROM cloud_folder WHERE id=? AND user_id=?", Integer.class, root, owner) == 0) throw new IllegalArgumentException("文件夹不存在");
        Deque<Long> q = new ArrayDeque<>(List.of(root));
        while (!q.isEmpty()) {
            long c = q.poll();
            if (!out.add(c)) continue;
            q.addAll(db.queryForList("SELECT id FROM cloud_folder WHERE user_id=? AND parent_id=?", Long.class, owner, c));
        }
    }

    // ---------------------------------------------------------------- 下载
    public ChatService.Download content(SessionUser me, long fileId) throws IOException {
        List<Map<String, Object>> r = db.queryForList("SELECT user_id,name,chat_file_id FROM cloud_file WHERE id=?", fileId);
        if (r.isEmpty()) throw new IllegalArgumentException("文件不存在");
        long owner = ((Number) r.get(0).get("user_id")).longValue();
        if (owner < 0) {
            if (groups.tier(me.id()) < 3 && myDept(me) != -owner) throw new AccessDeniedException("无权访问该部门的文件");
        } else {
            List<P> o = people("u.id=?", owner);
            if (o.isEmpty()) throw new IllegalArgumentException("文件不存在");
            if (o.get(0).active()) { mustSupervise(me, o.get(0)); db.update("INSERT INTO cloud_view_log(viewer_id,owner_id,file_id) VALUES(?,?,?)", me.id(), owner, fileId); }
            else mustHandle(me, o.get(0));
        }
        return files.readStored(((Number) r.get(0).get("chat_file_id")).longValue(), String.valueOf(r.get(0).get("name")));
    }

    // ---------------------------------------------------------------- 转存
    /** target=ME 转存到我的云上云；target=DEPT 转存到我所在部门的部门文件。原文件保留，直到空间被释放。 */
    @Transactional
    public Map<String, Object> transfer(SessionUser me, long userId, List<Long> fileIds, List<Long> folderIds, String target, Long destFolder) {
        P dep = departed(userId);
        mustHandle(me, dep);
        boolean toDept = "DEPT".equals(target);
        long dest = toDept ? -myDept(me) : me.id();
        if (toDept && groups.tier(me.id()) < 2) throw new AccessDeniedException("只有主管及以上可以转存到部门文件");
        if (destFolder != null && db.queryForObject("SELECT COUNT(*) FROM cloud_folder WHERE id=? AND user_id=?", Integer.class, destFolder, dest) == 0) throw new IllegalArgumentException("目标文件夹不存在");
        if (fileIds.isEmpty() && folderIds.isEmpty()) throw new IllegalArgumentException("请先选择要转存的文件或文件夹");

        Set<Long> srcFolders = new LinkedHashSet<>();
        for (Long f : folderIds) collectFolders(userId, f, srcFolders);
        Set<Long> srcFiles = new LinkedHashSet<>();
        for (Long id : fileIds) {
            if (db.queryForObject("SELECT COUNT(*) FROM cloud_file WHERE id=? AND user_id=?", Integer.class, id, userId) == 0) throw new IllegalArgumentException("文件不存在");
            srcFiles.add(id);
        }
        for (Long fo : srcFolders) srcFiles.addAll(db.queryForList("SELECT id FROM cloud_file WHERE user_id=? AND folder_id=?", Long.class, userId, fo));
        long total = 0;
        for (Long id : srcFiles) total += db.queryForObject("SELECT size_bytes FROM cloud_file WHERE id=?", Long.class, id);
        if (!toDept && cloud.usedOf(dest) + total > cloud.quotaOf(dest)) throw new IllegalArgumentException("你的云上云空间不足，请先清理或联系管理员调整容量");

        String wrapName = "接管-" + dep.realName() + "-" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        wrapName = uniqueFolderName(dest, destFolder, wrapName);
        long wrap = insert("INSERT INTO cloud_folder(user_id,parent_id,name) VALUES(?,?,?)", dest, destFolder, wrapName);
        Map<Long, Long> map = new HashMap<>();
        // 先按层级建文件夹：选中的顶层文件夹挂在 wrap 下，其子孙保持原有层级
        for (Long f : srcFolders) {
            Map<String, Object> row = db.queryForMap("SELECT parent_id,name FROM cloud_folder WHERE id=?", f);
            Long parent = row.get("parent_id") == null ? null : ((Number) row.get("parent_id")).longValue();
            Long newParent = parent != null && srcFolders.contains(parent) ? map.get(parent) : wrap;
            if (parent != null && srcFolders.contains(parent) && newParent == null) continue; // 父级尚未创建，下一轮处理
            map.put(f, insert("INSERT INTO cloud_folder(user_id,parent_id,name) VALUES(?,?,?)", dest, newParent, row.get("name")));
        }
        for (int guard = 0; guard < 10 && map.size() < srcFolders.size(); guard++) {
            for (Long f : srcFolders) {
                if (map.containsKey(f)) continue;
                Map<String, Object> row = db.queryForMap("SELECT parent_id,name FROM cloud_folder WHERE id=?", f);
                Long parent = ((Number) row.get("parent_id")).longValue();
                if (!map.containsKey(parent)) continue;
                map.put(f, insert("INSERT INTO cloud_folder(user_id,parent_id,name) VALUES(?,?,?)", dest, map.get(parent), row.get("name")));
            }
        }
        for (Long id : srcFiles) {
            Map<String, Object> f = db.queryForMap("SELECT folder_id,name,ext,size_bytes,chat_file_id FROM cloud_file WHERE id=?", id);
            Long fo = f.get("folder_id") == null ? null : ((Number) f.get("folder_id")).longValue();
            Long target2 = fo != null && map.containsKey(fo) ? map.get(fo) : wrap;
            files.retain(((Number) f.get("chat_file_id")).longValue());
            db.update("INSERT INTO cloud_file(user_id,folder_id,name,ext,size_bytes,chat_file_id) VALUES(?,?,?,?,?,?)", dest, target2, f.get("name"), f.get("ext"), f.get("size_bytes"), f.get("chat_file_id"));
        }
        return Map.of("files", srcFiles.size(), "folders", srcFolders.size(), "folderName", wrapName, "target", toDept ? "DEPT" : "ME");
    }

    private String uniqueFolderName(long owner, Long parent, String base) {
        String n = base;
        for (int i = 1; i < 100; i++) {
            Integer c = db.queryForObject("SELECT COUNT(*) FROM cloud_folder WHERE user_id=? AND parent_id <=> ? AND name=?", Integer.class, owner, parent, n);
            if (c == null || c == 0) return n;
            n = base + " (" + i + ")";
        }
        return base + "-" + System.currentTimeMillis();
    }

    private long insert(String sql, Object... args) {
        KeyHolder kh = new GeneratedKeyHolder();
        db.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
            return ps;
        }, kh);
        return kh.getKey().longValue();
    }

    // ---------------------------------------------------------------- 彻底释放
    @Transactional
    public Map<String, Object> release(SessionUser me, long userId) {
        P dep = departed(userId);
        mustHandle(me, dep);
        Integer going = db.queryForObject("SELECT COUNT(*) FROM sys_user WHERE id=? AND exit_state IN ('PENDING','LEFT')", Integer.class, userId);
        if (going != null && going > 0) throw new IllegalArgumentException("该用户的离职手续还没办结，办结并销户后才能彻底释放云空间；现在可以先把需要的文件转存走");
        int n = cloud.releaseUser(userId);
        db.update("DELETE FROM cloud_release_queue WHERE user_id=?", userId);
        db.update("DELETE FROM cloud_handover_notice WHERE user_id=?", userId);
        db.update("INSERT INTO sys_op_log(username,http_method,uri,action,request_body,success,created_at) VALUES(?,?,?,?,?,1,NOW())",
                me.username(), "DELETE", "/cloud/handover/" + userId, "离职交接：释放云空间", "彻底删除离职用户 " + dep.realName() + " 的云上云空间，共 " + n + " 个文件，不可恢复");
        return Map.of("released", n);
    }

    // ---------------------------------------------------------------- 通知
    @Scheduled(initialDelay = 150000, fixedDelay = 3600000)
    public void notifyPending() {
        try { doNotify(); } catch (RuntimeException e) { /* 表未就绪等情况下一轮再试 */ }
    }

    @Transactional
    public void doNotify() {
        db.update("DELETE FROM cloud_handover_notice WHERE user_id NOT IN (SELECT user_id FROM cloud_release_queue)");
        List<P> act = people("u.status=1");
        for (Map<String, Object> q : db.queryForList("SELECT user_id,since,TIMESTAMPDIFF(HOUR,NOW(),DATE_ADD(since,INTERVAL " + CloudService.AUTO_RELEASE_DAYS + " DAY)) hoursLeft FROM cloud_release_queue WHERE user_id>0")) {
            long uid = ((Number) q.get("user_id")).longValue();
            int hoursLeft = ((Number) q.get("hoursLeft")).intValue();
            int stage = hoursLeft <= 24 ? 2 : 1;
            List<P> d = people("u.id=?", uid);
            if (d.isEmpty() || d.get(0).active()) continue;
            Integer done = db.queryForObject("SELECT COUNT(*) FROM cloud_handover_notice WHERE user_id=? AND stage>=?", Integer.class, uid, stage);
            if (done != null && done > 0) continue;
            P dep = d.get(0);
            Set<Long> direct = responsible(dep, act).get(0);
            String title = stage == 1 ? "请接管离职人员的云上云文件：" + dep.realName() : "【最后一天】离职人员云上云文件即将自动删除：" + dep.realName();
            String body = dep.realName() + "（工号 " + dep.empNo() + "）已离职，其云上云里还有文件。请在「协同办公 → 部门文件与交接」中查看，把需要保留的文件转存到你的云上云或部门文件，然后释放该空间。"
                    + "超过 " + CloudService.AUTO_RELEASE_DAYS + " 天未处理，系统将自动删除该空间，删除后无法恢复。";
            for (P p : act) if (direct.contains(p.id())) messages.send(p.username(), "WARN", title, body, null, null, null);
            db.update("INSERT IGNORE INTO cloud_handover_notice(user_id,stage) VALUES(?,?)", uid, stage);
            if (stage == 2) db.update("INSERT IGNORE INTO cloud_handover_notice(user_id,stage) VALUES(?,1)", uid);
        }
    }
}
