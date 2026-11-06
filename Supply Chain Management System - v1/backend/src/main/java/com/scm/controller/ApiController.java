package com.scm.controller;

import com.scm.security.SessionUser;
import com.scm.service.PermissionService;
import com.scm.service.ScmService;
import com.scm.service.DepartmentService;
import com.scm.service.PublicIdService;
import com.scm.service.BatchApprovalService;
import com.scm.service.ChatService;
import com.scm.service.MailService;
import com.scm.service.RoleService;
import com.scm.service.UserImportService;
import com.scm.service.ShortcutService;
import com.scm.service.CloudService;
import com.scm.service.MasterImportService;
import com.scm.service.TraceService;
import com.scm.service.ExportService;
import com.scm.service.ExcelExporter;
import com.scm.service.MasterDataChangeService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class ApiController {
  private final ScmService svc;
  private final MasterDataChangeService masterDataChanges;
  private final PermissionService perms;
  private final DepartmentService departments;
  private final ExportService exports;
  private final PublicIdService publicIds;
  private final BatchApprovalService batch;
  private final ChatService chat;
  private final CloudService cloud;
  private final MasterImportService masterImport;
  private final TraceService traceService;
  private final MailService mail;
  private final RoleService roles;
  private final UserImportService userImport;
  private final ShortcutService shortcuts;
  private final byte[] key;
  private final long hours;
  public ApiController(ScmService svc, MasterDataChangeService masterDataChanges, PermissionService perms, DepartmentService departments, ExportService exports, PublicIdService publicIds, BatchApprovalService batch, ChatService chat, MailService mail, RoleService roles, UserImportService userImport, ShortcutService shortcuts, CloudService cloud, MasterImportService masterImport, TraceService traceService, @Value("${scm.jwt-secret}") String secret, @Value("${scm.jwt-hours}") long hours) throws Exception {
    this.svc=svc; this.masterDataChanges=masterDataChanges; this.perms=perms; this.departments=departments; this.exports=exports; this.publicIds=publicIds; this.batch=batch; this.chat=chat; this.mail=mail; this.roles=roles; this.userImport=userImport; this.shortcuts=shortcuts; this.cloud=cloud; this.masterImport=masterImport; this.traceService=traceService; this.key=MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.UTF_8)); this.hours=hours;
  }
  private Map<String,Object> ok(Object data) { return Map.of("code","OK","message","success","data",data==null?Map.of():data); }
  private void require(SessionUser u,String permission) { if(!perms.has(u,permission)) throw new AccessDeniedException("forbidden"); }

  /** 登录页的部门选择：只返回启用的一级部门名称和业务类型，不含任何人员信息。 */
  @GetMapping("/auth/departments") public Map<String,Object> loginDepartments() { return ok(departments.loginOptions()); }
  @PostMapping("/auth/login") public Map<String,Object> login(@RequestBody Map<String,Object> b) {
    Map<String,Object> result=svc.login(String.valueOf(b.get("username")),String.valueOf(b.get("password")),b.get("mode")==null?null:String.valueOf(b.get("mode")),b.get("deptId")==null||String.valueOf(b.get("deptId")).isBlank()?null:Long.valueOf(String.valueOf(b.get("deptId"))));
    // 同一账号同一时间只保留最后一次登录：每次登录换一个会话号，旧令牌里的会话号对不上就会被拒绝
    String sid=java.util.UUID.randomUUID().toString().replace("-","");
    svc.setSession(((Number)result.get("userId")).longValue(),sid);
    String token=Jwts.builder().subject(String.valueOf(result.get("userId"))).claim("tv",result.get("tokenVersion")).claim("sid",sid).issuedAt(new Date()).expiration(new Date(System.currentTimeMillis()+hours*3600000)).signWith(Keys.hmacShaKeyFor(key)).compact();
    return ok(Map.of("token",token,"user",result.get("user")));
  }
  @PostMapping("/auth/unlock") public Map<String,Object> unlock(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object> b) { return ok(svc.unlock(u,b.get("password")==null?"":String.valueOf(b.get("password")))); }
  @GetMapping("/auth/me") public Map<String,Object> me(@AuthenticationPrincipal SessionUser u) { return ok(svc.me(u)); }
  @PostMapping("/auth/change-password") public Map<String,Object> changePassword(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object> b) { return ok(svc.changePassword(u,b)); }
  @GetMapping("/profile") public Map<String,Object> profile(@AuthenticationPrincipal SessionUser u) { return ok(svc.profile(u.id())); }
  @GetMapping("/profile/overview") public Map<String,Object> profileOverview(@AuthenticationPrincipal SessionUser u) { return ok(publicIds.overview(u.id())); }
  @PutMapping("/profile/public-id") public Map<String,Object> changeMyPublicId(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object> b) { return ok(publicIds.change(u,u.id(),String.valueOf(b.get("publicId")))); }
  @PutMapping("/users/{id}/public-id") public Map<String,Object> changeUserPublicId(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@RequestBody Map<String,Object> b) { return ok(publicIds.change(u,id,String.valueOf(b.get("publicId")))); }
  @GetMapping("/users/{id}/public-id-history") public Map<String,Object> publicIdHistory(@AuthenticationPrincipal SessionUser u,@PathVariable Long id) { return ok(publicIds.history(u,id)); }
  @PutMapping("/profile") public Map<String,Object> saveProfile(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object> b) { return ok(svc.saveProfile(u,u.id(),b)); }
  @GetMapping("/users/{id}/profile") public Map<String,Object> targetProfile(@AuthenticationPrincipal SessionUser u,@PathVariable Long id) { Map<String,Object> target=svc.profile(id);boolean allowed=u.id()==id||"ADMIN".equals(u.role())||("MANAGER".equals(u.role())&&"OPERATOR".equals(target.get("role"))&&(perms.has(u,"user:view")||perms.has(u,"user:edit")));if(!allowed)throw new AccessDeniedException("forbidden");return ok(target); }
  @PutMapping("/users/{id}/profile") public Map<String,Object> saveTargetProfile(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@RequestBody Map<String,Object> b) { return ok(svc.saveProfile(u,id,b)); }
  @GetMapping("/dashboard") @PreAuthorize("@permissionService.has(authentication, 'dashboard:view')") public Map<String,Object> dashboard(@AuthenticationPrincipal SessionUser u) { return ok(svc.dashboard(u)); }

  @GetMapping("/products") @PreAuthorize("@permissionService.has(authentication, 'product:view')") public Map<String,Object> products(@AuthenticationPrincipal SessionUser u) { return ok(svc.products(u)); }
  @GetMapping("/products/history") @PreAuthorize("@permissionService.has(authentication, 'product:history')") public Map<String,Object> productHistory(@AuthenticationPrincipal SessionUser u) { return ok(svc.productHistory(u)); }
  @GetMapping("/products/{id}") @PreAuthorize("@permissionService.has(authentication, 'product:view')") public Map<String,Object> product(@AuthenticationPrincipal SessionUser u,@PathVariable Long id) { return ok(svc.resource(u,"product",id)); }
  @PostMapping("/products") public Map<String,Object> addProduct(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object>b) { return ok(svc.crud(u,"product","save",null,b)); }
  @PutMapping("/products/{id}") public Map<String,Object> editProduct(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@RequestBody Map<String,Object>b) { return ok(svc.crud(u,"product","save",id,b)); }
  @DeleteMapping("/products/{id}") public Map<String,Object> delProduct(@AuthenticationPrincipal SessionUser u,@PathVariable Long id) { return ok(svc.crud(u,"product","delete",id,Map.of())); }
  @GetMapping("/partners") @PreAuthorize("@permissionService.has(authentication, 'partner:view')") public Map<String,Object> partners(@AuthenticationPrincipal SessionUser u,@RequestParam(required=false)String type) { return ok(type==null?svc.masterList(u,"partner"," ORDER BY id DESC"):svc.masterList(u,"partner"," WHERE type=? ORDER BY id DESC",type)); }
  @GetMapping("/partners/{id}") @PreAuthorize("@permissionService.has(authentication, 'partner:view')") public Map<String,Object> partner(@AuthenticationPrincipal SessionUser u,@PathVariable Long id) { return ok(svc.resource(u,"partner",id)); }
  @PostMapping("/partners") public Map<String,Object> addPartner(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object>b) { return ok(svc.crud(u,"partner","save",null,b)); }
  @PutMapping("/partners/{id}") public Map<String,Object> editPartner(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@RequestBody Map<String,Object>b) { return ok(svc.crud(u,"partner","save",id,b)); }
  @DeleteMapping("/partners/{id}") public Map<String,Object> delPartner(@AuthenticationPrincipal SessionUser u,@PathVariable Long id) { return ok(svc.crud(u,"partner","delete",id,Map.of())); }
  @GetMapping("/warehouses") @PreAuthorize("@permissionService.has(authentication, 'warehouse:view')") public Map<String,Object> warehouses(@AuthenticationPrincipal SessionUser u) { return ok(svc.masterList(u,"warehouse"," ORDER BY id ASC")); }
  @GetMapping("/warehouses/{id}") @PreAuthorize("@permissionService.has(authentication, 'warehouse:view')") public Map<String,Object> warehouse(@AuthenticationPrincipal SessionUser u,@PathVariable Long id) { return ok(svc.resource(u,"warehouse",id)); }
  @PostMapping("/warehouses") public Map<String,Object> addWarehouse(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object>b) { return ok(svc.crud(u,"warehouse","save",null,b)); }
  @PutMapping("/warehouses/{id}") public Map<String,Object> editWarehouse(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@RequestBody Map<String,Object>b) { return ok(svc.crud(u,"warehouse","save",id,b)); }
  @DeleteMapping("/warehouses/{id}") public Map<String,Object> delWarehouse(@AuthenticationPrincipal SessionUser u,@PathVariable Long id) { return ok(svc.crud(u,"warehouse","delete",id,Map.of())); }
  @PostMapping("/{resource}/{id}/status") public Map<String,Object> resourceStatus(@AuthenticationPrincipal SessionUser u,@PathVariable String resource,@PathVariable Long id,@RequestBody Map<String,Object>b) {
    String table=switch(resource) { case "products" -> "product"; case "partners" -> "partner"; case "warehouses" -> "warehouse"; default -> throw new IllegalArgumentException("不支持状态切换的资料"); };
    return ok(svc.setResourceStatus(u,table,id,Integer.parseInt(String.valueOf(b.get("status")))));
  }

  @GetMapping("/orders") public Map<String,Object> orders(@AuthenticationPrincipal SessionUser u,@RequestParam(required=false)String type,@RequestParam(required=false)String status,@RequestParam(required=false)String keyword,@RequestParam(required=false)String from,@RequestParam(required=false)String to,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="20")int size) { return ok(svc.ordersPage(type,u,false,status,keyword,from,to,page,size)); }
  @GetMapping("/orders/history") public Map<String,Object> orderHistory(@AuthenticationPrincipal SessionUser u,@RequestParam(required=false)String type,@RequestParam(required=false)String keyword,@RequestParam(required=false)String from,@RequestParam(required=false)String to,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="20")int size) { return ok(svc.ordersPage(type,u,true,null,keyword,from,to,page,size)); }
  @GetMapping("/orders/{id}") public Map<String,Object> order(@AuthenticationPrincipal SessionUser u,@PathVariable Long id) { return ok(svc.getOrder(id,u)); }
  @PostMapping("/orders") public Map<String,Object> createOrder(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object>b) { return ok(svc.createOrder(u,b,String.valueOf(b.get("type")))); }
  @PutMapping("/orders/{id}") public Map<String,Object> updateOrder(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@RequestBody Map<String,Object>b) { return ok(svc.updateOrder(u,id,b)); }
  @PostMapping("/orders/{id}/submit") public Map<String,Object> submit(@AuthenticationPrincipal SessionUser u,@PathVariable Long id) { return ok(svc.submit(u,id)); }
  @PostMapping("/orders/{id}/place") public Map<String,Object> placeOrder(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@RequestBody(required=false) Map<String,Object> b) { return ok(svc.placeOrder(u,id,b)); }
  @PostMapping("/orders/{id}/close") public Map<String,Object> closeOrder(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@RequestBody Map<String,Object> b) { return ok(svc.closeOrder(u,id,str(b.get("reason")))); }
  @GetMapping("/purchase-returns") public Map<String,Object> purchaseReturns(@AuthenticationPrincipal SessionUser u,@RequestParam(required=false)String status,@RequestParam(required=false)String keyword,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="20")int size) { return ok(svc.returns(u,status,keyword,page,size)); }
  @PostMapping("/purchase-returns/{id}/confirm") public Map<String,Object> confirmReturn(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@RequestBody(required=false) Map<String,Object> b) { return ok(svc.confirmReturn(u,id,b==null?null:str(b.get("remark")))); }
  @PostMapping("/orders/{id}/cancel") public Map<String,Object> cancel(@AuthenticationPrincipal SessionUser u,@PathVariable Long id) { return ok(svc.cancel(u,id)); }
  @DeleteMapping("/orders/{id}") public Map<String,Object> deleteCancelledPurchase(@AuthenticationPrincipal SessionUser u,@PathVariable Long id) { return ok(svc.deleteCancelledPurchase(u,id)); }

  @GetMapping("/approvals") public Map<String,Object> approvals(@AuthenticationPrincipal SessionUser u,@RequestParam(required=false)String keyword,@RequestParam(required=false)String from,@RequestParam(required=false)String to) { return ok(svc.approvals(u,keyword,from,to)); }
  @GetMapping("/approvals/count") public Map<String,Object> approvalCount(@AuthenticationPrincipal SessionUser u) { return ok(Map.of("count",svc.approvalCount(u))); }
  @GetMapping("/approvals/history") @PreAuthorize("@permissionService.has(authentication, 'approval:view')") public Map<String,Object> approvalsHistory(@AuthenticationPrincipal SessionUser u,@RequestParam(required=false)String keyword,@RequestParam(required=false)String from,@RequestParam(required=false)String to) { return ok(svc.approvalsHistory(u,keyword,from,to)); }
  @GetMapping("/approvals/{id}") @PreAuthorize("@permissionService.has(authentication, 'approval:view')") public Map<String,Object> approvalDetail(@AuthenticationPrincipal SessionUser u,@PathVariable Long id) { return ok(svc.approvalDetail(u,id)); }
  @PostMapping("/approvals/{id}/approve") public Map<String,Object> approve(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@RequestBody(required=false)Map<String,Object>b) { return ok(svc.approve(u,id,true,b==null?"":String.valueOf(b.getOrDefault("comment","")))); }
  @PostMapping("/approvals/{id}/reject") public Map<String,Object> reject(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@RequestBody(required=false)Map<String,Object>b) { return ok(svc.approve(u,id,false,b==null?"":String.valueOf(b.getOrDefault("comment","")))); }
  @PostMapping("/approvals/batch-approve") public Map<String,Object> batchApproveOrders(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object> b) { return ok(batch.approveOrders(u,(List<?>)b.get("ids"))); }
  @PostMapping("/master-data/changes/batch-approve") public Map<String,Object> batchApproveChanges(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object> b) { return ok(batch.approveChanges(u,(List<?>)b.get("ids"))); }
  @GetMapping("/master-data/changes") public Map<String,Object> masterDataChanges(@AuthenticationPrincipal SessionUser u,@RequestParam(defaultValue="mine")String scope,@RequestParam(required=false)String resource,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="20")int size) { return ok(masterDataChanges.changes(u,scope,resource,page,size)); }
  @PostMapping("/master-data/changes/{id}/approve") public Map<String,Object> approveMasterDataChange(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@RequestBody(required=false)Map<String,Object>b) { return ok(masterDataChanges.review(u,id,true,b==null?"":String.valueOf(b.getOrDefault("comment","")))); }
  @PostMapping("/master-data/changes/{id}/reject") public Map<String,Object> rejectMasterDataChange(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@RequestBody(required=false)Map<String,Object>b) { return ok(masterDataChanges.review(u,id,false,b==null?"":String.valueOf(b.getOrDefault("comment","")))); }
  @GetMapping("/inventory") @PreAuthorize("@permissionService.has(authentication, 'inventory:view')") public Map<String,Object> inventory() { return ok(svc.inventory()); }
  @GetMapping("/inventory/warnings") @PreAuthorize("@permissionService.has(authentication, 'inventory:warning')") public Map<String,Object> inventoryWarnings() { return ok(svc.inventoryWarnings()); }
  @GetMapping("/inventory/batches") @PreAuthorize("@permissionService.has(authentication, 'inventory:view')") public Map<String,Object> batches() { return ok(svc.batches()); }
  @GetMapping("/inventory/movements") @PreAuthorize("@permissionService.has(authentication, 'inventory:movement')") public Map<String,Object> movements(@AuthenticationPrincipal SessionUser u,@RequestParam(required=false)String keyword,@RequestParam(required=false)String type,@RequestParam(required=false)String from,@RequestParam(required=false)String to,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="20")int size) { return ok(svc.movementsPage(keyword,type,from,to,u,page,size)); }
  @GetMapping("/inventory/history") @PreAuthorize("@permissionService.has(authentication, 'inventory:view')") public Map<String,Object> inventoryHistory(@AuthenticationPrincipal SessionUser u) { return ok(svc.inventoryHistory(u)); }
  @PostMapping("/inventory/receipts") public Map<String,Object> receive(@AuthenticationPrincipal SessionUser u,@RequestHeader(value="Idempotency-Key",required=false)String key,@RequestBody Map<String,Object>b) { return ok(svc.receive(u,b,key)); }
  @PostMapping("/inventory/shipments") public Map<String,Object> ship(@AuthenticationPrincipal SessionUser u,@RequestHeader(value="Idempotency-Key",required=false)String key,@RequestBody Map<String,Object>b) { return ok(svc.ship(u,b,key)); }
  @GetMapping("/notifications") @PreAuthorize("@permissionService.has(authentication, 'notification:view') or @permissionService.has(authentication, 'notification:read')") public Map<String,Object> notifications(@AuthenticationPrincipal SessionUser u) { return ok(Map.of("items",svc.notifications(u.id()),"unread",svc.unread(u.id()))); }
  @PostMapping("/notifications/{id}/read") @PreAuthorize("@permissionService.has(authentication, 'notification:read')") public Map<String,Object> read(@AuthenticationPrincipal SessionUser u,@PathVariable Long id) { svc.markRead(u.id(),id); return ok(Map.of("ok",true)); }
  @PostMapping("/notifications/{id}/unread") @PreAuthorize("@permissionService.has(authentication, 'notification:read')") public Map<String,Object> unread(@AuthenticationPrincipal SessionUser u,@PathVariable Long id) { svc.markUnread(u.id(),id); return ok(Map.of("ok",true)); }
  @DeleteMapping("/notifications/{id}") @PreAuthorize("@permissionService.has(authentication, 'notification:read')") public Map<String,Object> clearNotification(@AuthenticationPrincipal SessionUser u,@PathVariable Long id) { svc.clearNotification(u.id(),id); return ok(Map.of("ok",true)); }
  @DeleteMapping("/notifications") @PreAuthorize("@permissionService.has(authentication, 'notification:read')") public Map<String,Object> clearNotifications(@AuthenticationPrincipal SessionUser u) { svc.clearNotifications(u.id()); return ok(Map.of("ok",true)); }
  @PostMapping("/notifications/read-all") @PreAuthorize("@permissionService.has(authentication, 'notification:read')") public Map<String,Object> readAll(@AuthenticationPrincipal SessionUser u) { svc.readAll(u.id()); return ok(Map.of("ok",true)); }
  @GetMapping("/reports/overview") @PreAuthorize("@permissionService.has(authentication, 'report:view')") public Map<String,Object> report(@AuthenticationPrincipal SessionUser u,@RequestParam(required=false)String deptIds,@RequestParam(required=false)Long warehouseId) { return ok(svc.report(u,parseIds(deptIds),warehouseId)); }
  private static List<Long> parseIds(String csv){if(csv==null||csv.isBlank())return null;List<Long> out=new ArrayList<>();for(String x:csv.split(","))if(!x.isBlank())out.add(Long.valueOf(x.trim()));return out;}
  @PostMapping("/export/{module}") public org.springframework.http.ResponseEntity<byte[]> exportModule(@AuthenticationPrincipal SessionUser u,@PathVariable String module,@RequestBody(required=false) Map<String,Object> b) {
    List<Long> ids=null;if(b!=null&&b.get("ids") instanceof List<?> xs){ids=new java.util.ArrayList<>();for(Object x:xs)ids.add(Long.valueOf(String.valueOf(x)));}
    ExportService.Result r=exports.export(u,module,ids);
    return org.springframework.http.ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=export.xlsx").contentType(org.springframework.http.MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).body(r.bytes());
  }
  @GetMapping("/reports/export") @PreAuthorize("@permissionService.has(authentication, 'report:export')") public void export(@AuthenticationPrincipal SessionUser u,HttpServletResponse response,@RequestParam(required=false)String keyword,@RequestParam(required=false)Long warehouseId,@RequestParam(required=false)String deptIds)throws IOException {
    if(warehouseId!=null)require(u,"warehouse:view");
    response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"); response.setHeader(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=inventory-report.xlsx");
    String by=u.realName()==null||u.realName().isBlank()?u.username():u.realName();
    response.getOutputStream().write(ExcelExporter.build("库存报表","库存报表",List.of(ExcelExporter.Col.text("商品编码","code",16),ExcelExporter.Col.text("商品名称","name",26),ExcelExporter.Col.text("所属部门","dept_name",16),ExcelExporter.Col.text("单位","unit",8),ExcelExporter.Col.decimal("当前库存","quantity",12),ExcelExporter.Col.decimal("安全库存","safety_stock",12),ExcelExporter.Col.money("库存金额","amount",14)),svc.reportRows(u,keyword,warehouseId,parseIds(deptIds)),by));
  }
  @GetMapping("/users") @PreAuthorize("@permissionService.has(authentication, 'user:view')") public Map<String,Object> users(@AuthenticationPrincipal SessionUser u,@RequestParam(required=false)String keyword,@RequestParam(required=false)String role,@RequestParam(required=false)String status,@RequestParam(required=false)String deptId) { return ok(svc.users(u,keyword,role,status,deptId)); }
  @GetMapping("/departments") @PreAuthorize("@permissionService.has(authentication, 'department:view')") public Map<String,Object> departments(@AuthenticationPrincipal SessionUser u,@RequestParam(required=false)String keyword,@RequestParam(required=false)String status) { return ok(departments.list(u,keyword,status)); }
  @GetMapping("/departments/assignable") @PreAuthorize("@permissionService.has(authentication, 'user:create')") public Map<String,Object> departmentAssignable(@AuthenticationPrincipal SessionUser u) { return ok(departments.assignable(u)); }
  @GetMapping("/departments/options") public Map<String,Object> departmentOptions() { return ok(departments.options()); }
  @GetMapping("/departments/leader-candidates") @PreAuthorize("@permissionService.has(authentication, 'department:view')") public Map<String,Object> leaderCandidates(@AuthenticationPrincipal SessionUser u) { return ok(departments.leaderCandidates(u)); }
  @PostMapping("/departments") public Map<String,Object> addDepartment(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object>b) { return ok(departments.save(u,null,b)); }
  @PutMapping("/departments/{id}") public Map<String,Object> editDepartment(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@RequestBody Map<String,Object>b) { return ok(departments.save(u,id,b)); }
  @DeleteMapping("/departments/{id}") public Map<String,Object> delDepartment(@AuthenticationPrincipal SessionUser u,@PathVariable Long id) { return ok(departments.delete(u,id)); }
  @GetMapping("/departments/{id}/members") public Map<String,Object> deptMembers(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@RequestParam(defaultValue="false")boolean includeChildren,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="20")int size,@RequestParam(required=false)String keyword) { return ok(departments.members(u,id,includeChildren,page,size,keyword)); }
  @GetMapping("/departments/{id}/addable-users") public Map<String,Object> addableUsers(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@RequestParam(required=false)String keyword) { return ok(departments.addableUsers(u,id,keyword)); }
  @PostMapping("/departments/{id}/members") public Map<String,Object> addDeptMember(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@RequestBody Map<String,Object>b) { return ok(departments.addMember(u,id,Long.parseLong(String.valueOf(b.get("userId"))))); }
  @DeleteMapping("/departments/{id}/members/{userId}") public Map<String,Object> removeDeptMember(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@PathVariable Long userId) { return ok(departments.removeMember(u,id,userId)); }
  @PutMapping("/departments/members/{userId}") public Map<String,Object> editDeptMember(@AuthenticationPrincipal SessionUser u,@PathVariable Long userId,@RequestBody Map<String,Object>b) { return ok(departments.editMember(u,userId,b)); }
  @SuppressWarnings("unchecked") @PostMapping("/departments/members/move-batch") public Map<String,Object> moveDeptMembers(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object>b) { return ok(departments.moveMembers(u,(java.util.List<Map<String,Object>>)b.get("items"),Long.parseLong(String.valueOf(b.get("toDeptId"))))); }
  @PostMapping("/departments/members/move") public Map<String,Object> moveDeptMember(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object>b) { return ok(departments.moveMember(u,Long.parseLong(String.valueOf(b.get("userId"))),Long.parseLong(String.valueOf(b.get("fromDeptId"))),Long.parseLong(String.valueOf(b.get("toDeptId"))))); }
  @GetMapping("/users/action-targets") public Map<String,Object> userActionTargets(@AuthenticationPrincipal SessionUser u) { return ok(svc.userActionTargets(u)); }
  @PostMapping("/users") public Map<String,Object> addUser(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object>b) { return ok(svc.saveUser(u,b,null)); }
  @PutMapping("/users/{id}") public Map<String,Object> editUser(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@RequestBody Map<String,Object>b) { return ok(svc.saveUser(u,b,id)); }
  @PostMapping("/users/{id}/status") public Map<String,Object> userStatus(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@RequestBody Map<String,Object>b) { return ok(svc.setUserStatus(u,id,Integer.parseInt(String.valueOf(b.get("status"))))); }
  @PostMapping("/users/{id}/reset-password") public Map<String,Object> resetPassword(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@RequestBody Map<String,Object>b) { return ok(svc.resetUserPassword(u,id,b)); }
  @GetMapping("/permissions") @PreAuthorize("hasRole('ADMIN') and @permissionService.has(authentication, 'user:assign_perm')") public Map<String,Object> permissionCatalog() { return ok(perms.catalog()); }
  @GetMapping("/users/{id}/permissions") @PreAuthorize("hasRole('ADMIN') and @permissionService.has(authentication, 'user:assign_perm')") public Map<String,Object> userPermissions(@PathVariable Long id) { return ok(svc.userPermissions(id)); }
  @PutMapping("/users/{id}/permissions") public Map<String,Object> saveUserPermissions(@AuthenticationPrincipal SessionUser u,@PathVariable Long id,@RequestBody Map<String,Object>b) { return ok(svc.saveUserPermissions(u,id,b)); }
  @DeleteMapping("/users/{id}/permissions") public Map<String,Object> resetUserPermissions(@AuthenticationPrincipal SessionUser u,@PathVariable Long id) { return ok(svc.resetUserPermissions(u,id)); }
  @GetMapping("/permissions/roles/{role}") @PreAuthorize("hasRole('ADMIN') and @permissionService.has(authentication, 'user:assign_perm')") public Map<String,Object> rolePermissions(@PathVariable String role) { return ok(Map.of("role",role,"permissions",perms.rolePermissions(role))); }
  @PutMapping("/permissions/roles/{role}") public Map<String,Object> saveRolePermissions(@AuthenticationPrincipal SessionUser u,@PathVariable String role,@RequestBody Map<String,Object>b) { return ok(svc.saveRolePermissions(u,role,b)); }
  @GetMapping("/audit-logs") @PreAuthorize("hasRole('ADMIN')") public Map<String,Object> auditLogs(@RequestParam(required=false)String username,@RequestParam(required=false)String module,@RequestParam(required=false)String action,@RequestParam(required=false)String from,@RequestParam(required=false)String to,@RequestParam(required=false)String keyword,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="20")int size) { return ok(svc.auditLogsPage(username,module,action,from,to,keyword,page,size)); }
  @GetMapping("/audit-logs/{id}") @PreAuthorize("hasRole('ADMIN')") public Map<String,Object> auditLogDetail(@PathVariable long id) { return ok(svc.auditLogDetail(id)); }
  @GetMapping("/audit-logs/export") @PreAuthorize("@permissionService.has(authentication, 'log:export')") public org.springframework.http.ResponseEntity<byte[]> exportAuditLogs(@AuthenticationPrincipal SessionUser u,@RequestParam(required=false)String username,@RequestParam(required=false)String module,@RequestParam(required=false)String action,@RequestParam(required=false)String from,@RequestParam(required=false)String to,@RequestParam(required=false)String keyword) {
    byte[] bytes=svc.exportAuditLogs(u,username,module,action,from,to,keyword);
    String name="操作日志_"+java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))+".xlsx";
    return org.springframework.http.ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,org.springframework.http.ContentDisposition.attachment().filename(name,java.nio.charset.StandardCharsets.UTF_8).build().toString()).contentType(org.springframework.http.MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).body(bytes);
  }

  // ===== 群组空间 =====
  @GetMapping("/chat/conversations") @PreAuthorize("@permissionService.has(authentication, 'chat:view')") public Map<String,Object> chatConversations(@AuthenticationPrincipal SessionUser u) { return ok(Map.of("items",chat.conversations(u))); }
  @GetMapping("/chat/unread") @PreAuthorize("@permissionService.has(authentication, 'chat:view')") public Map<String,Object> chatUnread(@AuthenticationPrincipal SessionUser u) { return ok(Map.of("count",chat.unreadTotal(u))); }
  @GetMapping("/chat/conversations/{id}/members") @PreAuthorize("@permissionService.has(authentication, 'chat:view')") public Map<String,Object> chatMembers(@AuthenticationPrincipal SessionUser u,@PathVariable long id) { return ok(chat.members(u,id)); }
  @GetMapping("/chat/conversations/{id}/messages") @PreAuthorize("@permissionService.has(authentication, 'chat:view')") public Map<String,Object> chatMessages(@AuthenticationPrincipal SessionUser u,@PathVariable long id,@RequestParam(required=false)Long afterId,@RequestParam(required=false)Long beforeId,@RequestParam(required=false)Long from,@RequestParam(defaultValue="30")int limit) { return ok(chat.messages(u,id,afterId,beforeId,from,limit)); }
  @PostMapping("/chat/conversations/{id}/messages") @PreAuthorize("@permissionService.has(authentication, 'chat:send')") public Map<String,Object> chatSend(@AuthenticationPrincipal SessionUser u,@PathVariable long id,@RequestBody Map<String,Object> b) { return ok(chat.sendText(u,id,b.get("clientMsgId")==null?null:String.valueOf(b.get("clientMsgId")),b.get("content")==null?null:String.valueOf(b.get("content")),b.get("quoteId")==null?null:((Number)b.get("quoteId")).longValue())); }
  @PostMapping(value="/chat/conversations/{id}/files",consumes="multipart/form-data") @PreAuthorize("@permissionService.has(authentication, 'chat:send')") public Map<String,Object> chatSendFile(@AuthenticationPrincipal SessionUser u,@PathVariable long id,@RequestParam String clientMsgId,@RequestParam("file") org.springframework.web.multipart.MultipartFile file) throws IOException { return ok(chat.sendFile(u,id,clientMsgId,file)); }
  @PostMapping("/chat/conversations/{id}/read") @PreAuthorize("@permissionService.has(authentication, 'chat:view')") public Map<String,Object> chatRead(@AuthenticationPrincipal SessionUser u,@PathVariable long id,@RequestBody Map<String,Object> b) { return ok(chat.markRead(u,id,b.get("lastId")==null?0L:((Number)b.get("lastId")).longValue())); }
  @GetMapping("/chat/conversations/{id}/draft") @PreAuthorize("@permissionService.has(authentication, 'chat:view')") public Map<String,Object> chatDraft(@AuthenticationPrincipal SessionUser u,@PathVariable long id) { return ok(chat.getDraft(u,id)); }
  @PutMapping("/chat/conversations/{id}/draft") @PreAuthorize("@permissionService.has(authentication, 'chat:view')") public Map<String,Object> chatSaveDraft(@AuthenticationPrincipal SessionUser u,@PathVariable long id,@RequestBody Map<String,Object> b) { return ok(chat.saveDraft(u,id,b.get("content")==null?"":String.valueOf(b.get("content")))); }
  @PostMapping("/chat/messages/{id}/recall") @PreAuthorize("@permissionService.has(authentication, 'chat:send')") public Map<String,Object> chatRecall(@AuthenticationPrincipal SessionUser u,@PathVariable long id) { return ok(chat.recall(u,id)); }
  @GetMapping("/chat/messages/{id}/file") @PreAuthorize("@permissionService.has(authentication, 'chat:view')") public org.springframework.http.ResponseEntity<byte[]> chatFile(@AuthenticationPrincipal SessionUser u,@PathVariable long id,@RequestParam(defaultValue="false")boolean thumb,@RequestParam(defaultValue="false")boolean download) throws IOException {
    // 缩略图/预览只需要 chat:view；点“下载”才要求 chat:download
    if(download&&!perms.has(u,"chat:download"))throw new AccessDeniedException("当前账号没有下载文件的权限");
    ChatService.Download d=chat.download(u,id,thumb,perms.has(u,"chat:favorite"));
    boolean inline=!download&&d.mime().startsWith("image/");
    org.springframework.http.ContentDisposition cd=(inline?org.springframework.http.ContentDisposition.inline():org.springframework.http.ContentDisposition.attachment()).filename(d.name(),StandardCharsets.UTF_8).build();
    return org.springframework.http.ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,cd.toString()).header("X-Content-Type-Options","nosniff").contentType(org.springframework.http.MediaType.parseMediaType(inline?d.mime():"application/octet-stream")).body(d.data());
  }
  private static String str(Object o){return o==null?"":String.valueOf(o);}
  private static List<Long> longs(Object o){List<Long> r=new ArrayList<>();if(o instanceof java.util.Collection<?> c)for(Object x:c)if(x!=null)r.add(((Number)x).longValue());return r;}
  @PostMapping("/chat/conversations/{id}/location") @PreAuthorize("@permissionService.has(authentication, 'chat:send')") public Map<String,Object> chatLocation(@AuthenticationPrincipal SessionUser u,@PathVariable long id,@RequestBody Map<String,Object> b) { if(b.get("lat")==null||b.get("lng")==null)throw new IllegalArgumentException("缺少位置坐标"); return ok(chat.sendLocation(u,id,str(b.get("clientMsgId")),str(b.get("name")),str(b.get("address")),((Number)b.get("lat")).doubleValue(),((Number)b.get("lng")).doubleValue())); }
  @PostMapping("/chat/messages/hide") @PreAuthorize("@permissionService.has(authentication, 'chat:view')") public Map<String,Object> chatHide(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object> b) { return ok(chat.hideMessages(u,longs(b.get("ids")))); }
  @SuppressWarnings("unchecked")
  @PostMapping("/chat/forward") @PreAuthorize("@permissionService.has(authentication, 'chat:send')") public Map<String,Object> chatForward(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object> b) { return ok(chat.forward(u,longs(b.get("messageIds")),b.get("targets") instanceof List<?> t?(List<Map<String,Object>>)t:List.of(),Boolean.TRUE.equals(b.get("merge")))); }
  @GetMapping("/chat/conversations/{id}/search") @PreAuthorize("@permissionService.has(authentication, 'chat:view')") public Map<String,Object> chatSearch(@AuthenticationPrincipal SessionUser u,@PathVariable long id,@RequestParam String keyword,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="20")int size) { return ok(chat.search(u,id,keyword,page,size)); }
  @GetMapping("/chat/conversations/{id}/info") @PreAuthorize("@permissionService.has(authentication, 'chat:view')") public Map<String,Object> chatInfo(@AuthenticationPrincipal SessionUser u,@PathVariable long id) { return ok(chat.info(u,id)); }
  @PutMapping("/chat/conversations/{id}/settings") @PreAuthorize("@permissionService.has(authentication, 'chat:view')") public Map<String,Object> chatSettings(@AuthenticationPrincipal SessionUser u,@PathVariable long id,@RequestBody Map<String,Object> b) { return ok(chat.saveSettings(u,id,b)); }
  @PutMapping("/chat/conversations/{id}/announcement") @PreAuthorize("@permissionService.has(authentication, 'chat:send')") public Map<String,Object> chatAnnouncement(@AuthenticationPrincipal SessionUser u,@PathVariable long id,@RequestBody Map<String,Object> b) { return ok(chat.setAnnouncement(u,id,str(b.get("content")))); }
  @PostMapping("/chat/conversations/{id}/announcement/seen") @PreAuthorize("@permissionService.has(authentication, 'chat:view')") public Map<String,Object> chatAnnouncementSeen(@AuthenticationPrincipal SessionUser u,@PathVariable long id) { return ok(chat.announcementSeen(u,id)); }
  @PostMapping(value="/chat/conversations/{id}/avatar",consumes="multipart/form-data") @PreAuthorize("@permissionService.has(authentication, 'chat:send')") public Map<String,Object> chatSetAvatar(@AuthenticationPrincipal SessionUser u,@PathVariable long id,@RequestParam("file") org.springframework.web.multipart.MultipartFile file) throws IOException { return ok(chat.setGroupAvatar(u,id,file)); }
  @GetMapping("/chat/conversations/{id}/avatar") @PreAuthorize("@permissionService.has(authentication, 'chat:view')") public org.springframework.http.ResponseEntity<byte[]> chatGroupAvatar(@AuthenticationPrincipal SessionUser u,@PathVariable long id) throws IOException { ChatService.Download d=chat.groupAvatar(u,id); return org.springframework.http.ResponseEntity.ok().header("X-Content-Type-Options","nosniff").contentType(org.springframework.http.MediaType.parseMediaType(d.mime().startsWith("image/")?d.mime():"application/octet-stream")).body(d.data()); }
  @PostMapping("/chat/conversations/{id}/mute") @PreAuthorize("@permissionService.has(authentication, 'chat:send')") public Map<String,Object> chatMute(@AuthenticationPrincipal SessionUser u,@PathVariable long id,@RequestBody Map<String,Object> b) { return ok(chat.setMute(u,id,((Number)b.get("userId")).longValue(),Boolean.TRUE.equals(b.get("on")))); }
  @PostMapping("/chat/conversations/{id}/clear") @PreAuthorize("@permissionService.has(authentication, 'chat:view')") public Map<String,Object> chatClear(@AuthenticationPrincipal SessionUser u,@PathVariable long id,@RequestBody(required=false) Map<String,Object> b) { Map<String,Object> r=new LinkedHashMap<>(chat.clearHistory(u,id)); if(b!=null&&Boolean.TRUE.equals(b.get("alsoCloud")))r.put("cloudDeleted",cloud.deleteFromConversation(u.id(),id)); return ok(r); }
  // ---- 云上云
  private static Long optLong(Object o){return o==null||String.valueOf(o).isBlank()?null:Long.valueOf(String.valueOf(o));}
  @GetMapping("/cloud/overview") @PreAuthorize("@permissionService.has(authentication, 'cloud:view')") public Map<String,Object> cloudOverview(@AuthenticationPrincipal SessionUser u) { return ok(cloud.overview(u)); }
  @GetMapping("/cloud/list") @PreAuthorize("@permissionService.has(authentication, 'cloud:view')") public Map<String,Object> cloudList(@AuthenticationPrincipal SessionUser u,@RequestParam(required=false)Long folderId,@RequestParam(required=false)String keyword,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="50")int size) { return ok(cloud.list(u,folderId,keyword,page,size)); }
  @GetMapping("/cloud/folders") @PreAuthorize("@permissionService.has(authentication, 'cloud:view')") public Map<String,Object> cloudFolders(@AuthenticationPrincipal SessionUser u) { return ok(Map.of("items",cloud.allFolders(u))); }
  @PostMapping("/cloud/folders") @PreAuthorize("@permissionService.has(authentication, 'cloud:view')") public Map<String,Object> cloudNewFolder(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object> b) { return ok(cloud.createFolder(u,optLong(b.get("parentId")),str(b.get("name")))); }
  @PutMapping("/cloud/folders/{id}") @PreAuthorize("@permissionService.has(authentication, 'cloud:view')") public Map<String,Object> cloudRenameFolder(@AuthenticationPrincipal SessionUser u,@PathVariable long id,@RequestBody Map<String,Object> b) { return ok(cloud.renameFolder(u,id,str(b.get("name")))); }
  @PutMapping("/cloud/files/{id}") @PreAuthorize("@permissionService.has(authentication, 'cloud:view')") public Map<String,Object> cloudRenameFile(@AuthenticationPrincipal SessionUser u,@PathVariable long id,@RequestBody Map<String,Object> b) { return ok(cloud.renameFile(u,id,str(b.get("name")))); }
  @PostMapping(value="/cloud/upload",consumes="multipart/form-data") @PreAuthorize("@permissionService.has(authentication, 'cloud:view')") public Map<String,Object> cloudUpload(@AuthenticationPrincipal SessionUser u,@RequestParam(required=false)Long folderId,@RequestParam("file") org.springframework.web.multipart.MultipartFile file) throws IOException { return ok(cloud.upload(u,folderId,file)); }
  @PostMapping("/cloud/save-from-chat") @PreAuthorize("@permissionService.has(authentication, 'cloud:view')") public Map<String,Object> cloudSaveFromChat(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object> b) { return ok(cloud.saveFromChat(u,((Number)b.get("messageId")).longValue(),optLong(b.get("folderId")),null)); }
  @PostMapping("/cloud/move") @PreAuthorize("@permissionService.has(authentication, 'cloud:view')") public Map<String,Object> cloudMove(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object> b) { return ok(cloud.move(u,longs(b.get("fileIds")),longs(b.get("folderIds")),optLong(b.get("targetFolderId")))); }
  @PostMapping("/cloud/copy") @PreAuthorize("@permissionService.has(authentication, 'cloud:view')") public Map<String,Object> cloudCopy(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object> b) { return ok(cloud.copy(u,longs(b.get("fileIds")),optLong(b.get("targetFolderId")))); }
  @PostMapping("/cloud/delete") @PreAuthorize("@permissionService.has(authentication, 'cloud:view')") public Map<String,Object> cloudDelete(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object> b) { return ok(cloud.delete(u,longs(b.get("fileIds")),longs(b.get("folderIds")))); }
  @GetMapping("/cloud/files/{id}/content") @PreAuthorize("@permissionService.has(authentication, 'cloud:view')") public org.springframework.http.ResponseEntity<byte[]> cloudContent(@AuthenticationPrincipal SessionUser u,@PathVariable long id) throws IOException { ChatService.Download d=cloud.content(u,id); return org.springframework.http.ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,org.springframework.http.ContentDisposition.attachment().filename(d.name(),StandardCharsets.UTF_8).build().toString()).header("X-Content-Type-Options","nosniff").contentType(org.springframework.http.MediaType.APPLICATION_OCTET_STREAM).body(d.data()); }
  @GetMapping("/cloud/admin/users") @PreAuthorize("hasRole('ADMIN') and @permissionService.has(authentication, 'cloud:manage')") public Map<String,Object> cloudAdminUsers(@AuthenticationPrincipal SessionUser u,@RequestParam(required=false)String keyword,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="20")int size) { return ok(cloud.adminUsers(u,keyword,page,size)); }
  @PutMapping("/cloud/admin/quota") @PreAuthorize("hasRole('ADMIN') and @permissionService.has(authentication, 'cloud:manage')") public Map<String,Object> cloudSetQuota(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object> b) { return ok(cloud.setQuota(u,((Number)b.get("userId")).longValue(),((Number)b.get("quotaGb")).doubleValue())); }
  @DeleteMapping("/cloud/admin/users/{id}/space") @PreAuthorize("hasRole('ADMIN') and @permissionService.has(authentication, 'cloud:manage')") public Map<String,Object> cloudRelease(@AuthenticationPrincipal SessionUser u,@PathVariable long id) { return ok(cloud.releaseSpace(u,id)); }
  @GetMapping("/chat/contacts") @PreAuthorize("@permissionService.has(authentication, 'chat:view')") public Map<String,Object> chatContacts(@AuthenticationPrincipal SessionUser u,@RequestParam(required=false)String keyword,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="50")int size) { return ok(chat.contacts(u,keyword,page,size)); }
  @GetMapping("/chat/contacts/{id}") @PreAuthorize("@permissionService.has(authentication, 'chat:view')") public Map<String,Object> chatContact(@AuthenticationPrincipal SessionUser u,@PathVariable long id) { return ok(chat.contactProfile(u,id)); }
  @PostMapping("/chat/contacts/{id}/reveal-phone") @PreAuthorize("@permissionService.has(authentication, 'chat:view')") public Map<String,Object> chatReveal(@AuthenticationPrincipal SessionUser u,@PathVariable long id) { return ok(chat.revealPhone(u,id)); }
  @PostMapping("/chat/direct") @PreAuthorize("@permissionService.has(authentication, 'chat:send')") public Map<String,Object> chatDirect(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object> b) { return ok(chat.openDirect(u,((Number)b.get("userId")).longValue())); }
  @GetMapping("/chat/favorites") @PreAuthorize("@permissionService.has(authentication, 'chat:favorite')") public Map<String,Object> chatFavorites(@AuthenticationPrincipal SessionUser u,@RequestParam(required=false)String type,@RequestParam(required=false)String keyword,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="20")int size) { return ok(chat.favorites(u,type,keyword,page,size)); }
  @PostMapping("/chat/messages/{id}/favorite") @PreAuthorize("@permissionService.has(authentication, 'chat:favorite')") public Map<String,Object> chatFavorite(@AuthenticationPrincipal SessionUser u,@PathVariable long id) { return ok(chat.favorite(u,id)); }
  @DeleteMapping("/chat/favorites/{id}") @PreAuthorize("@permissionService.has(authentication, 'chat:favorite')") public Map<String,Object> chatUnfavorite(@AuthenticationPrincipal SessionUser u,@PathVariable long id) { return ok(chat.unfavorite(u,id)); }

  // ===== 站内信 =====
  private static List<Long> ids(String csv) { List<Long> r=new ArrayList<>(); if(csv!=null)for(String x:csv.split(","))if(!x.isBlank())r.add(Long.parseLong(x.trim())); return r; }
  @GetMapping("/mail/unread") @PreAuthorize("@permissionService.has(authentication, 'mail:view')") public Map<String,Object> mailUnread(@AuthenticationPrincipal SessionUser u) { return ok(Map.of("count",mail.unread(u))); }
  @GetMapping("/mail/inbox") @PreAuthorize("@permissionService.has(authentication, 'mail:view')") public Map<String,Object> mailInbox(@AuthenticationPrincipal SessionUser u,@RequestParam(defaultValue="false")boolean unreadOnly,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="20")int size) { return ok(mail.inbox(u,unreadOnly,page,size)); }
  @GetMapping("/mail/sent") @PreAuthorize("@permissionService.has(authentication, 'mail:view')") public Map<String,Object> mailSent(@AuthenticationPrincipal SessionUser u,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="20")int size) { return ok(mail.sent(u,page,size)); }
  @GetMapping("/mail/options") @PreAuthorize("@permissionService.has(authentication, 'mail:send')") public Map<String,Object> mailOptions(@AuthenticationPrincipal SessionUser u) { return ok(mail.options(u)); }
  @GetMapping("/mail/{id}") @PreAuthorize("@permissionService.has(authentication, 'mail:view')") public Map<String,Object> mailDetail(@AuthenticationPrincipal SessionUser u,@PathVariable long id) { return ok(mail.detail(u,id,perms.has(u,"mail:reply"))); }
  @PostMapping(value="/mail",consumes="multipart/form-data") @PreAuthorize("@permissionService.has(authentication, 'mail:send')") public Map<String,Object> mailSend(@AuthenticationPrincipal SessionUser u,@RequestParam String subject,@RequestParam String body,@RequestParam String scopeType,@RequestParam(required=false)String deptIds,@RequestParam(required=false)String userIds,@RequestParam(value="files",required=false)List<org.springframework.web.multipart.MultipartFile> files) throws IOException { return ok(mail.send(u,subject,body,scopeType,ids(deptIds),ids(userIds),files)); }
  @PostMapping(value="/mail/{id}/reply",consumes="multipart/form-data") @PreAuthorize("@permissionService.has(authentication, 'mail:reply')") public Map<String,Object> mailReply(@AuthenticationPrincipal SessionUser u,@PathVariable long id,@RequestParam String body,@RequestParam(value="files",required=false)List<org.springframework.web.multipart.MultipartFile> files) throws IOException { return ok(mail.reply(u,id,body,files)); }
  @GetMapping("/mail/attachments/{id}") @PreAuthorize("@permissionService.has(authentication, 'mail:view')") public org.springframework.http.ResponseEntity<byte[]> mailAttachment(@AuthenticationPrincipal SessionUser u,@PathVariable long id) throws IOException {
    ChatService.Download d=mail.attachment(u,id);
    return org.springframework.http.ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,org.springframework.http.ContentDisposition.attachment().filename(d.name(),StandardCharsets.UTF_8).build().toString()).header("X-Content-Type-Options","nosniff").contentType(org.springframework.http.MediaType.APPLICATION_OCTET_STREAM).body(d.data());
  }

  // ===== 角色管理 =====
  @GetMapping("/roles") @PreAuthorize("hasRole('ADMIN')") public Map<String,Object> roleList() { return ok(Map.of("items",roles.list())); }
  @GetMapping("/roles/options") public Map<String,Object> roleOptions(@AuthenticationPrincipal SessionUser u) { return ok(Map.of("items",roles.options(u))); }
  @PostMapping("/roles") @PreAuthorize("hasRole('ADMIN')") public Map<String,Object> roleCreate(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object> b) { return ok(roles.create(u,b)); }
  @PutMapping("/roles/{id}") @PreAuthorize("hasRole('ADMIN')") public Map<String,Object> roleUpdate(@AuthenticationPrincipal SessionUser u,@PathVariable long id,@RequestBody Map<String,Object> b) { return ok(roles.update(u,id,b)); }
  @DeleteMapping("/roles/{id}") @PreAuthorize("hasRole('ADMIN')") public Map<String,Object> roleDelete(@AuthenticationPrincipal SessionUser u,@PathVariable long id) { return ok(roles.delete(u,id)); }

  // ===== 用户批量导入 =====
  @GetMapping("/users/import/template") @PreAuthorize("@permissionService.has(authentication, 'user:import')") public org.springframework.http.ResponseEntity<byte[]> importTemplate(@AuthenticationPrincipal SessionUser u) throws IOException {
    String name="用户批量导入模板_"+java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))+".xlsx";
    return org.springframework.http.ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,org.springframework.http.ContentDisposition.attachment().filename(name,java.nio.charset.StandardCharsets.UTF_8).build().toString()).contentType(org.springframework.http.MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).body(userImport.template(u));
  }
  @PostMapping(value="/users/import",consumes="multipart/form-data") @PreAuthorize("@permissionService.has(authentication, 'user:import')") public Map<String,Object> importUsers(@AuthenticationPrincipal SessionUser u,@RequestParam("file") org.springframework.web.multipart.MultipartFile file) throws IOException { return ok(userImport.importUsers(u,file)); }

  // ===== 基础资料批量导入（module: products / partners / warehouses；权限在服务内按 xxx:import 校验） =====
  @GetMapping("/trace") public Map<String,Object> trace(@AuthenticationPrincipal SessionUser u,@RequestParam(required=false)Long warehouseId,@RequestParam(required=false)Long productId,@RequestParam(required=false)Long partnerId,@RequestParam(required=false)Long movementId,@RequestParam(defaultValue="20")int limit) { return ok(traceService.trace(u,warehouseId,productId,partnerId,movementId,limit)); }
  @GetMapping("/org/overview") public Map<String,Object> orgOverview(@AuthenticationPrincipal SessionUser u) { if(!"ADMIN".equals(u.role()))throw new org.springframework.security.access.AccessDeniedException("forbidden"); return ok(svc.organizationStats()); }
  @GetMapping("/master/departments") public Map<String,Object> masterDepartments(@AuthenticationPrincipal SessionUser u) { return ok(masterImport.deptOptions(u)); }
  @GetMapping("/master/{module}/import/template") public org.springframework.http.ResponseEntity<byte[]> masterTemplate(@AuthenticationPrincipal SessionUser u,@PathVariable String module) throws IOException {
    String label=switch(module){case "products"->"商品";case "partners"->"合作伙伴";default->"仓库";};
    return org.springframework.http.ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,org.springframework.http.ContentDisposition.attachment().filename(label+"导入模板.xlsx",java.nio.charset.StandardCharsets.UTF_8).build().toString()).contentType(org.springframework.http.MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).body(masterImport.template(u,module));
  }
  @PostMapping(value="/master/{module}/import",consumes="multipart/form-data") public Map<String,Object> masterImport(@AuthenticationPrincipal SessionUser u,@PathVariable String module,@RequestParam("file") org.springframework.web.multipart.MultipartFile file) throws IOException { return ok(masterImport.importFile(u,module,file)); }

  // ===== 实时角标 =====
  /** 一次返回各处的未读数和待办数，前端统一轮询这个接口，不再各页面各自刷新。 */
  @GetMapping("/badges") public Map<String,Object> badges(@AuthenticationPrincipal SessionUser u) {
    Map<String,Object> m=new LinkedHashMap<>();
    m.put("chat",perms.has(u,"chat:view")?chat.unreadTotal(u):0);
    m.put("mail",perms.has(u,"mail:view")?mail.unread(u):0);
    m.put("approvals",svc.approvalCount(u));
    m.put("notifications",perms.has(u,"notification:view")||perms.has(u,"notification:read")?svc.unread(u.id()):0);
    return ok(m);
  }
  // ===== 工作台快捷方式 =====
  @GetMapping("/shortcuts") public Map<String,Object> shortcutList(@AuthenticationPrincipal SessionUser u) { return ok(Map.of("items",shortcuts.list(u.id()))); }
  @PutMapping("/shortcuts") public Map<String,Object> shortcutSave(@AuthenticationPrincipal SessionUser u,@RequestBody Map<String,Object> b) {
    Object raw=b.get("items"); List<Map<String,Object>> items=new ArrayList<>();
    if(raw instanceof List<?> l)for(Object o:l)if(o instanceof Map<?,?> mm){Map<String,Object> x=new LinkedHashMap<>();mm.forEach((k,v)->x.put(String.valueOf(k),v));items.add(x);}
    return ok(Map.of("items",shortcuts.replace(u.id(),items)));
  }
}
