package com.chenglian.scm.chat;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 组织架构 → 群与职级规则（只读计算，不写库）。
 * 职级：4 管理员 > 1 其他账号。
 * 群：① 管理层群（总经理+全部经理+全部主管）② 每位经理一个「经理-主管」群（经理+其管辖的主管）
 *     ③ 每个部门一个部门群（部门主管+部门成员）。
 */
@Component
public class ChatGroups {

    public record Desired(String kind, long refId, String title, Set<Long> members) {}

    /** 新系统只有四个平行角色，没有经理—主管层级，下面三项保留为空，职级只区分管理员与普通账号 */
    public static final Map<String, List<String>> SUPERVISEES = Map.of();
    public static final Set<String> DIRECTORS = Set.of();
    public static final Set<String> SUPERVISORS = Set.of();

    private final JdbcTemplate db;
    private final ConcurrentHashMap<Long, Object[]> tierCache = new ConcurrentHashMap<>();

    public ChatGroups(JdbcTemplate db) {
        this.db = db;
    }

    public static int tierOf(Collection<String> roles) {
        if (roles.contains("ADMIN")) return 4;
        for (String r : roles) if (DIRECTORS.contains(r)) return 3;
        for (String r : roles) if (SUPERVISORS.contains(r)) return 2;
        return 1;
    }

    public static String tierCode(int t) {
        return switch (t) { case 4 -> "ADMIN"; case 3 -> "DIRECTOR"; case 2 -> "MANAGER"; default -> "OPERATOR"; };
    }

    public static String tierName(int t) {
        return switch (t) { case 4 -> "管理员"; case 3 -> "经理"; case 2 -> "主管"; default -> "员工"; };
    }

    /** 职级，缓存 20 秒 */
    public int tier(long userId) {
        Object[] e = tierCache.get(userId);
        long now = System.currentTimeMillis();
        if (e != null && now - (Long) e[0] < 20000) return (Integer) e[1];
        int t = tierOf(db.queryForList("SELECT r.code FROM sys_user_role ur JOIN sys_role r ON r.id=ur.role_id WHERE ur.user_id=?", String.class, userId));
        if (tierCache.size() > 5000) tierCache.clear();
        tierCache.put(userId, new Object[]{now, t});
        return t;
    }

    public boolean isActive(long userId) {
        Integer n = db.queryForObject("SELECT COUNT(*) FROM sys_user WHERE id=? AND status=1 AND deleted=0", Integer.class, userId);
        return n != null && n > 0;
    }

    /** 我能在通讯录里看到、发起私聊的人：总经理/管理员看全部；其他人看自己所在各群的同伴。 */
    public Set<Long> visibleUserIds(long userId) {
        Set<Long> ids = new HashSet<>();
        if (tier(userId) >= 4) {
            ids.addAll(db.queryForList("SELECT id FROM sys_user WHERE status=1 AND deleted=0", Long.class));
        } else {
            ids.addAll(db.queryForList("SELECT DISTINCT y.user_id FROM chat_member x JOIN chat_conversation c ON c.id=x.conversation_id AND c.conv_type='GROUP' "
                    + "JOIN chat_member y ON y.conversation_id=x.conversation_id AND y.left_at IS NULL JOIN sys_user u ON u.id=y.user_id AND u.status=1 AND u.deleted=0 "
                    + "WHERE x.user_id=? AND x.left_at IS NULL", Long.class, userId));
        }
        ids.remove(userId);
        return ids;
    }

    private record Person(long id, String name, Long deptId, Set<String> roles) {}

    private List<Person> people() {
        Map<Long, Person> m = new LinkedHashMap<>();
        for (Map<String, Object> r : db.queryForList("SELECT u.id,u.real_name,u.dept_id,r.code FROM sys_user u LEFT JOIN sys_user_role ur ON ur.user_id=u.id LEFT JOIN sys_role r ON r.id=ur.role_id "
                + "WHERE u.status=1 AND u.deleted=0 ORDER BY u.id")) {
            long id = ((Number) r.get("id")).longValue();
            Person p = m.computeIfAbsent(id, k -> new Person(id, String.valueOf(r.get("real_name")), r.get("dept_id") == null ? null : ((Number) r.get("dept_id")).longValue(), new HashSet<>()));
            if (r.get("code") != null) p.roles().add((String) r.get("code"));
        }
        return new ArrayList<>(m.values());
    }

    /** 当前组织架构下应该存在的所有群及成员 */
    public List<Desired> desired() {
        tierCache.clear();
        List<Person> ps = people();
        List<Desired> out = new ArrayList<>();
        Set<Long> mgmt = new LinkedHashSet<>();
        for (Person p : ps) if (tierOf(p.roles()) >= 2) mgmt.add(p.id());
        if (mgmt.size() >= 2) out.add(new Desired("MGMT", 0, "管理层群", mgmt));
        for (Person d : ps) {
            for (String role : d.roles()) {
                if (!DIRECTORS.contains(role)) continue;
                List<String> sub = SUPERVISEES.getOrDefault(role, List.of());
                Set<Long> members = new LinkedHashSet<>();
                members.add(d.id());
                for (Person s : ps) if (s.roles().stream().anyMatch(sub::contains)) members.add(s.id());
                if (members.size() >= 2) {
                    out.add(new Desired("MANAGER", d.id(), d.name() + "的管理组", members));
                    break;
                }
            }
        }
        for (Map<String, Object> d : db.queryForList("SELECT id,name FROM sys_dept WHERE deleted=0 AND parent_id<>0 ORDER BY id")) {
            long id = ((Number) d.get("id")).longValue();
            Set<Long> members = new LinkedHashSet<>();
            for (Person p : ps) if (p.deptId() != null && p.deptId() == id && tierOf(p.roles()) < 4) members.add(p.id());
            out.add(new Desired("DEPT", id, String.valueOf(d.get("name")), members));
        }
        return out;
    }
}
