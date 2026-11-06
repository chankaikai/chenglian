package com.scm.service;

import com.scm.security.ClientIp;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 统一写操作日志。数据库保存英文编码（便于筛选），页面和导出一律用 {@link #moduleLabel}/{@link #actionLabel} 显示中文。
 * 新产生的日志，若调用方给出的详情不含中文，会自动补成「角色姓名 + 动作 + 模块 +「对象名」（编号）」的中文句子。
 * 不记录密码、聊天正文和完整证件号。
 */
@Component
public class AuditLogger {
  public static final String HISTORY = "历史操作";
  private static final Pattern CJK = Pattern.compile("[\\u4e00-\\u9fa5]");
  private static final Map<String, String> MODULES = Map.ofEntries(
      Map.entry("ORDER", "订单管理"), Map.entry("USER", "用户管理"), Map.entry("product", "商品资料"), Map.entry("partner", "合作伙伴"),
      Map.entry("warehouse", "仓库管理"), Map.entry("department", "部门管理"), Map.entry("AUTH", "登录认证"), Map.entry("MASTER_CHANGE", "资料审批"),
      Map.entry("INVENTORY", "库存管理"), Map.entry("EXPORT", "数据导出"), Map.entry("CHAT", "群组空间"), Map.entry("MAIL", "站内信"), Map.entry("CLOUD", "云上云"), Map.entry("ROLE", "角色管理"), Map.entry("REPORT", "报表中心"),
      Map.entry("user", "用户管理"), Map.entry("PERMISSION", "权限管理"), Map.entry("NOTIFICATION", "通知中心"));
  private static final Map<String, String> ACTIONS = Map.ofEntries(
      Map.entry("CREATE", "新增"), Map.entry("UPDATE", "修改"), Map.entry("DELETE", "删除"), Map.entry("APPROVE", "批准"), Map.entry("REJECT", "驳回"),
      Map.entry("SUBMIT", "提交"), Map.entry("CANCEL", "取消"), Map.entry("RECEIVE", "采购入库"), Map.entry("PLACE_ORDER", "采购下单"), Map.entry("CLOSE", "采购结案"), Map.entry("RETURN", "退货处理"), Map.entry("SHIP", "销售出库"), Map.entry("COMPLETE", "完成"),
      Map.entry("ENABLE", "启用"), Map.entry("DISABLE", "停用"), Map.entry("RESTORE", "恢复"), Map.entry("RESET_PASSWORD", "重置密码"),
      Map.entry("CHANGE_PASSWORD", "修改密码"), Map.entry("ASSIGN_PERMISSION", "分配权限"), Map.entry("UPDATE_PROFILE", "修改个人信息"),
      Map.entry("LOGIN_SUCCESS", "登录成功"), Map.entry("LOGIN_LOCKED", "登录锁定"), Map.entry("LOGIN_UNLOCKED", "登录解锁"), Map.entry("EXPORT", "导出"),
      Map.entry("MEMBER_ADD", "增加人员"), Map.entry("MEMBER_EDIT", "编辑人员"), Map.entry("MEMBER_MOVE", "调动人员"), Map.entry("MEMBER_REMOVE", "移出人员"),
      Map.entry("LEADER_CHANGE", "更换负责人"), Map.entry("PUBLIC_ID_CHANGE", "修改个人ID"), Map.entry("VIEW_PHONE", "查看完整手机号"),
      Map.entry("DOWNLOAD", "下载文件"), Map.entry("MAIL_SEND", "发送站内信"), Map.entry("IMPORT", "批量导入"), Map.entry("UNLOCK", "解除锁屏"), Map.entry("MUTE", "群内禁言"), Map.entry("UNMUTE", "解除禁言"), Map.entry("ASSIGN_ROLE_PERMISSION", "配置角色权限"), Map.entry("MAIL_REPLY", "回复站内信"), Map.entry("BATCH_APPROVE", "批量批准"), Map.entry("MASTER_DATA_CREATE", "新增资料"),
      Map.entry("MASTER_DATA_UPDATE", "修改资料"), Map.entry("MASTER_DATA_DELETE", "删除资料"), Map.entry("SUBMIT_CHANGE", "提交资料变更"));
  private static final Map<String, String> ROLES = Map.of("ADMIN", "管理员", "MANAGER", "经理", "OPERATOR", "业务员");

  private final JdbcTemplate db;
  public AuditLogger(JdbcTemplate db) { this.db = db; }

  public static String moduleLabel(Object code) { return code == null ? HISTORY : MODULES.getOrDefault(String.valueOf(code), HISTORY); }
  public static String actionLabel(Object code) { return code == null ? HISTORY : ACTIONS.getOrDefault(String.valueOf(code), HISTORY); }
  public static String roleLabel(Object code) { return code == null ? "" : ROLES.getOrDefault(String.valueOf(code), String.valueOf(code)); }
  public static boolean hasChinese(String s) { return s != null && CJK.matcher(s).find(); }

  /** userId 可为空（例如不存在的账号登录失败）。 */
  public void log(Long userId, String action, String resource, long resourceId, String detail) {
    String text = hasChinese(detail) ? detail : describe(userId, action, resource, resourceId, detail);
    db.update("INSERT INTO audit_log(user_id,action,resource,resource_id,detail,ip) VALUES(?,?,?,?,?,?)", userId, action, resource, resourceId, text, ClientIp.resolve());
  }

  private String describe(Long userId, String action, String resource, long id, String raw) {
    String who = "系统";
    if (userId != null) {
      List<Map<String, Object>> u = db.queryForList("SELECT role,COALESCE(real_name,username) n FROM sys_user WHERE id=?", userId);
      if (!u.isEmpty()) who = roleLabel(u.get(0).get("role")) + String.valueOf(u.get(0).get("n"));
    }
    String target = targetName(resource, id);
    String tail = raw == null || raw.isBlank() || "saved".equals(raw) ? "" : "，备注 " + raw;
    return who + actionLabel(action) + "了" + moduleLabel(resource) + (target.isEmpty() ? "" : "「" + target + "」") + "（编号 " + id + "）" + tail;
  }

  private String targetName(String resource, long id) {
    try {
      String sql = switch (String.valueOf(resource)) {
        case "ORDER" -> "SELECT order_no FROM biz_order WHERE id=?";
        case "USER" -> "SELECT COALESCE(real_name,username) FROM sys_user WHERE id=?";
        case "product", "partner", "warehouse", "department" -> "SELECT name FROM " + resource + " WHERE id=?";
        default -> null;
      };
      if (sql == null) return "";
      List<String> r = db.queryForList(sql, String.class, id);
      return r.isEmpty() || r.get(0) == null ? "" : r.get(0);
    } catch (Exception e) { return ""; }
  }

  private static final Pattern PHONE_IN_TEXT = Pattern.compile("(?<!\\d)(1[3-9]\\d)\\d{4}(\\d{4})(?!\\d)");
  public static String maskPhonesInText(String text) { return text == null ? "" : PHONE_IN_TEXT.matcher(text).replaceAll("$1****$2"); }
  /** 手机号打码：13812341234 → 138****1234；用于导出和日志展示。 */
  public static String maskPhone(String phone) {
    if (phone == null) return "";
    String p = phone.trim();
    return p.length() >= 7 ? p.substring(0, 3) + "****" + p.substring(p.length() - 4) : p;
  }
}
