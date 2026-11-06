package com.scm.service;

import com.scm.security.SessionUser;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import static com.scm.service.ExcelExporter.Col;

/**
 * 管理类模块的统一导出。前端传入当前勾选（或当前搜索结果）的记录编号，
 * 后端按各模块原有的可见范围重新取数，再按编号过滤，避免通过导出越权看到不该看的数据。
 */
@Service
public class ExportService {
  private static final Map<String, String> PARTNER_TYPE = Map.of("SUPPLIER", "供应商", "CUSTOMER", "客户");
  private static final Map<String, String> ROLE = Map.of("ADMIN", "系统管理员", "MANAGER", "运营经理", "OPERATOR", "业务专员");
  private static final Map<String, String> ORDER_STATUS = Map.of("DRAFT", "草稿", "PENDING", "待审批", "APPROVED", "待下单", "ORDERED", "已下单", "REJECTED", "已驳回", "IN_PROGRESS", "执行中", "COMPLETED", "已完成", "CANCELLED", "已取消");
  private static final Map<String, String> ORDER_TYPE = Map.of("PURCHASE", "采购", "SALE", "销售");

  private final ScmService svc;
  private final DepartmentService departments;
  private final PermissionService permissions;

  public ExportService(ScmService svc, DepartmentService departments, PermissionService permissions) { this.svc = svc; this.departments = departments; this.permissions = permissions; }

  public record Result(byte[] bytes, String fileName) {}

  public Result export(SessionUser actor, String module, List<Long> ids) {
    Set<Long> wanted = ids == null ? null : new LinkedHashSet<>(ids);
    String name = actor.realName() != null && !actor.realName().isBlank() ? actor.realName() : actor.username();
    return switch (module) {
      case "products" -> build(actor, "product:view", "商品资料", "商品资料", List.of(Col.text("商品编码", "code", 16), Col.text("商品名称", "name", 24), Col.text("类别", "category", 14), Col.text("单位", "unit", 8), Col.money("采购价", "purchase_price", 12), Col.money("销售价", "sale_price", 12), Col.decimal("安全库存", "safety_stock", 12), Col.label("状态", "status", 8, ExcelExporter.ENABLED)), filter(svc.products(actor), wanted), name);
      case "partners" -> build(actor, "partner:view", "合作伙伴", "合作伙伴", List.of(Col.text("伙伴编码", "code", 16), Col.text("名称", "name", 26), Col.label("类型", "type", 10, PARTNER_TYPE), Col.text("联系人", "contact", 12), Col.text("电话", "phone", 16), Col.text("地址", "address", 30), Col.label("状态", "status", 8, ExcelExporter.ENABLED)), filter(svc.masterList(actor, "partner", " ORDER BY id DESC"), wanted), name);
      case "warehouses" -> build(actor, "warehouse:view", "仓库管理", "仓库管理", List.of(Col.text("仓库编码", "code", 16), Col.text("仓库名称", "name", 24), Col.text("地址", "address", 34), Col.label("状态", "status", 8, ExcelExporter.ENABLED)), filter(svc.masterList(actor, "warehouse", " ORDER BY id ASC"), wanted), name);
      case "departments" -> build(actor, "department:view", "部门管理", "部门管理", List.of(Col.text("部门编码", "code", 14), Col.text("部门名称", "name", 22), Col.text("上级部门", "parent_name", 20), Col.text("负责人", "manager_name", 14), Col.integer("直属人数", "member_count", 10), Col.label("状态", "status", 8, ExcelExporter.ENABLED), Col.text("备注", "remark", 28)), filter(departments.list(actor, null, null), wanted), name);
      case "users" -> build(actor, "user:view", "用户管理", "用户管理", List.of(Col.text("账号", "username", 16), Col.text("姓名", "real_name", 14), Col.text("角色", "role_name", 14), Col.text("所属部门", "dept_name", 18), Col.text("工号", "employee_no", 14), Col.text("电话", "phone", 16), Col.label("状态", "status", 8, ExcelExporter.ENABLED), Col.time("创建时间", "created_at", 18)), filter(svc.users(actor, null, null, null, null), wanted), name);
      case "purchase", "sales" -> {
        boolean purchase = "purchase".equals(module);
        yield build(actor, purchase ? "purchase:export" : "sale:export", purchase ? "采购订单" : "销售订单", purchase ? "采购订单" : "销售订单", List.of(Col.text("订单号", "order_no", 26), Col.label("类型", "order_type", 8, ORDER_TYPE), Col.text(purchase ? "供应商" : "客户", "partner_name", 22), Col.text("仓库", "warehouse_name", 16), Col.label("状态", "status", 10, ORDER_STATUS), Col.money("订单金额", "total_amount", 14), Col.integer("明细数", "item_count", 8), Col.text("创建人", "creator_name", 12), Col.time("创建时间", "created_at", 18), Col.text("备注", "remark", 24)), filter(svc.orders(purchase ? "PURCHASE" : "SALE", actor), wanted), name);
      }
      case "inventory" -> build(actor, "inventory:export", "库存余额", "库存余额", List.of(Col.text("仓库", "warehouse_name", 18), Col.text("商品编码", "product_code", 16), Col.text("商品名称", "product_name", 24), Col.text("单位", "unit", 8), Col.decimal("账面库存", "quantity", 12), Col.decimal("已预留", "reserved_qty", 12), Col.decimal("安全库存", "safety_stock", 12)), filter(svc.inventory(), wanted), name);
      default -> throw new IllegalArgumentException("不支持导出的模块");
    };
  }

  private Result build(SessionUser actor, String permission, String title, String sheet, List<Col> cols, List<Map<String, Object>> rows, String by) {
    if (!permissions.has(actor, permission)) throw new AccessDeniedException("缺少权限：" + permission);
    ExcelExporter.Theme theme = switch (title) {
      case "商品资料" -> ExcelExporter.Theme.INDIGO;
      case "合作伙伴" -> ExcelExporter.Theme.GREEN;
      case "仓库管理" -> ExcelExporter.Theme.ORANGE;
      case "部门管理" -> ExcelExporter.Theme.PURPLE;
      case "用户管理" -> ExcelExporter.Theme.TEAL;
      default -> ExcelExporter.Theme.NAVY;
    };
    return new Result(ExcelExporter.build(title, sheet, cols, rows, by, theme), title + ".xlsx");
  }

  private List<Map<String, Object>> filter(List<Map<String, Object>> rows, Set<Long> wanted) {
    if (wanted == null) return rows;
    return rows.stream().filter(r -> r.get("id") instanceof Number n && wanted.contains(n.longValue())).toList();
  }
}
