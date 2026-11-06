package com.scm.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.scm.security.SessionUser;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Maker-checker workflow for sensitive product, partner and warehouse master data. */
@Service
public class MasterDataChangeService {
  private static final Map<String,List<String>> FIELDS=Map.of(
      "product",List.of("code","name","category","spec","unit","purchase_price","sale_price","safety_stock","status"),
      "partner",List.of("code","name","type","contact","phone","address","status"),
      "warehouse",List.of("code","name","address","capacity","storage_type","builder","status"),
      "department",List.of("code","name","parent_id","sort_no","remark","status"),
      "user",List.of("real_name","employee_no","id_card","phone","job_title"));
  private static final Map<String,String> LABELS=Map.of("product","商品","partner","合作伙伴","warehouse","仓库","department","部门","user","用户资料");
  private static String table(String resource){return "user".equals(resource)?"sys_user":resource;}
  private final JdbcTemplate db;
  private final ObjectMapper mapper;
  private final PermissionService permissions;
  private final AuditLogger auditLogger;
  private final OrgScope org;

  public MasterDataChangeService(JdbcTemplate db,ObjectMapper mapper,PermissionService permissions,AuditLogger auditLogger,OrgScope org){this.org=org;this.auditLogger=auditLogger;this.db=db;this.mapper=mapper;this.permissions=permissions;}

  /** Returns null for admin changes (which apply immediately), otherwise creates an approval request. */
  @Transactional
  public Map<String,Object> requestIfRequired(SessionUser actor,String resource,String operation,Long id,
      Map<String,Object> before,Map<String,Object> after){
    if("ADMIN".equals(actor.role()))return null;
    List<String> fields=fields(resource);
    if("user".equals(resource)&&!"UPDATE".equals(operation))throw new IllegalArgumentException("用户资料仅支持修改申请");
    if("department".equals(resource)&&!"DELETE".equals(operation))assertDepartmentParent(id,after.get("parent_id")==null||String.valueOf(after.get("parent_id")).isBlank()?null:Long.valueOf(String.valueOf(after.get("parent_id"))));
    if(!List.of("MANAGER","OPERATOR").contains(actor.role()))throw new AccessDeniedException("无权变更基础资料");
    if(id!=null){Integer pending=db.queryForObject("SELECT COUNT(*) FROM master_data_change_request WHERE resource_type=? AND resource_id=? AND status='PENDING'",Integer.class,resource,id);if(pending!=null&&pending>0)throw new IllegalArgumentException("该资料已有待审批变更，请等待审批完成后再提交");}
    Object code=after.get("code");
    if(code!=null&&!String.valueOf(code).isBlank()){
      String sql="SELECT COUNT(*) FROM "+table(resource)+" WHERE code=? AND (? IS NULL OR id<>?)";
      Integer duplicate=db.queryForObject(sql,Integer.class,code,id,id);
      if(duplicate!=null&&duplicate>0)throw new IllegalArgumentException("编码已被其他资料使用");
      if("CREATE".equals(operation)){
        for(String pendingData:db.queryForList("SELECT after_data FROM master_data_change_request WHERE resource_type=? AND operation='CREATE' AND status='PENDING'",String.class,resource)){
          if(String.valueOf(code).equals(String.valueOf(readMap(pendingData).get("code"))))throw new IllegalArgumentException("已有相同编码的新增申请正在审批");
        }
      }
    }
    // 审批人：同一业务单元（一级部门）里除本人外的经理；没有其他经理时由管理员审批
    List<Long> targets=org.notifyTargets(actor.id());boolean byManager=!org.approvers(actor.id()).isEmpty();
    String reviewerRole=byManager?"MANAGER":"ADMIN";
    String requestNo="MD-"+System.currentTimeMillis()+"-"+UUID.randomUUID().toString().substring(0,6).toUpperCase();
    String beforeJson=before==null?null:write(before),afterJson=write(after);
    KeyHolder keys=new GeneratedKeyHolder();
    db.update(connection->{var ps=connection.prepareStatement("INSERT INTO master_data_change_request(request_no,resource_type,resource_id,operation,requester_id,requester_role,reviewer_role,status,before_data,after_data) VALUES(?,?,?,?,?,?,?,'PENDING',?,?)",java.sql.Statement.RETURN_GENERATED_KEYS);ps.setString(1,requestNo);ps.setString(2,resource);if(id==null)ps.setNull(3,java.sql.Types.BIGINT);else ps.setLong(3,id);ps.setString(4,operation);ps.setLong(5,actor.id());ps.setString(6,actor.role());ps.setString(7,reviewerRole);ps.setString(8,beforeJson);ps.setString(9,afterJson);return ps;},keys);
    Number generated=keys.getKey();if(generated==null)throw new IllegalStateException("无法创建资料变更申请");long requestId=generated.longValue();
    audit(actor.id(),"SUBMIT","MASTER_CHANGE",requestId,resource+" "+operation+" "+requestNo);
    for(Long target:targets)notifyUser(target,"基础资料变更待审批",requestNo+" · "+LABELS.getOrDefault(resource,resource)+" · "+String.valueOf(after.getOrDefault("name",after.getOrDefault("real_name",after.get("code")))),"MASTER_CHANGE",requestId);
    return Map.of("pendingApproval",true,"requestId",requestId,"requestNo",requestNo,"reviewerRole",reviewerRole,"fields",fields);
  }

  public Map<String,Object> changes(SessionUser actor,String scope,String resource,int page,int size){
    if(resource!=null&&!resource.isBlank())fields(resource);
    boolean review="review".equals(scope);
    if(review&&!hasApprovalPermission(actor))throw new AccessDeniedException("无权查看审批队列");
    StringBuilder where=new StringBuilder(" WHERE 1=1");
    List<Object> args=new ArrayList<>();
    if(review){
      where.append(" AND r.status='PENDING'");
      if("ADMIN".equals(actor.role())){ /* 管理员可处理全部申请 */ }
      else if("MANAGER".equals(actor.role())){
        // 只看本部门（同一业务单元）成员提交的申请，且不含自己的
        List<Long> unit=org.unitUserIds(actor.id());unit.remove(Long.valueOf(actor.id()));
        if(unit.isEmpty())where.append(" AND 1=0");
        else where.append(" AND r.requester_id IN ("+String.join(",",unit.stream().map(String::valueOf).toList())+")");
      }
      else throw new AccessDeniedException("无权查看审批队列");
    }else{where.append(" AND r.requester_id=?");args.add(actor.id());}
    if(resource!=null&&!resource.isBlank()){where.append(" AND r.resource_type=?");args.add(resource);}
    int safeSize=Math.min(Math.max(size,1),100),safePage=Math.max(page,1);
    Long total=db.queryForObject("SELECT COUNT(*) FROM master_data_change_request r"+where,Long.class,args.toArray());
    List<Object> pageArgs=new ArrayList<>(args);pageArgs.add(safeSize);pageArgs.add((long)(safePage-1)*safeSize);
    List<Map<String,Object>> items=db.queryForList("SELECT r.*,CASE WHEN r.requester_id IS NULL THEN NULL ELSE COALESCE(u.real_name,u.username,'未知用户') END requester_name,CASE WHEN r.reviewer_id IS NULL THEN NULL ELSE COALESCE(v.real_name,v.username,'未知用户') END reviewer_name FROM master_data_change_request r LEFT JOIN sys_user u ON u.id=r.requester_id LEFT JOIN sys_user v ON v.id=r.reviewer_id"+where+" ORDER BY r.created_at DESC,r.id DESC LIMIT ? OFFSET ?",pageArgs.toArray());
    for(Map<String,Object> row:items){if(row.get("requester_name")==null)row.put("requester_name","未知用户");row.put("before_data",readMap((String)row.get("before_data")));row.put("after_data",readMap((String)row.get("after_data")));row.put("can_review",review&&canReview(actor,row));}
    Map<String,Object> result=new LinkedHashMap<>();result.put("items",items);result.put("total",total==null?0:total);result.put("page",safePage);result.put("size",safeSize);
    return result;
  }

  @Transactional
  public Map<String,Object> review(SessionUser actor,long id,boolean approved,String comment){
    String needed=approved?"master_data:approve":"approval:reject";
    if(!permissions.has(actor,needed))throw new AccessDeniedException("缺少审批权限");
    if(!approved&&(comment==null||comment.isBlank()))throw new IllegalArgumentException("驳回原因必填");
    List<Map<String,Object>> rows=db.queryForList("SELECT * FROM master_data_change_request WHERE id=? FOR UPDATE",id);
    if(rows.isEmpty())throw new IllegalArgumentException("变更申请不存在");
    Map<String,Object> request=rows.get(0);
    if(!"PENDING".equals(request.get("status")))throw new IllegalArgumentException("该申请已经处理");
    if(!canReview(actor,request))throw new AccessDeniedException("当前角色不是该申请的上一级审批人");
    if(approved)applyChange(request,actor);
    db.update("UPDATE master_data_change_request SET status=?,review_comment=?,reviewer_id=?,reviewed_at=CURRENT_TIMESTAMP,updated_at=CURRENT_TIMESTAMP WHERE id=? AND status='PENDING'",approved?"APPROVED":"REJECTED",blankToNull(comment),actor.id(),id);
    String action=approved?"APPROVE":"REJECT";
    audit(actor.id(),action,"MASTER_CHANGE",id,comment==null?"":comment);
    notifyUser(((Number)request.get("requester_id")).longValue(),"基础资料申请结果",String.valueOf(request.get("request_no"))+" 已"+(approved?"批准":"驳回"),"MASTER_CHANGE",id);
    Map<String,Object> result=new LinkedHashMap<>(request);result.put("status",approved?"APPROVED":"REJECTED");result.put("reviewer_id",actor.id());result.put("reviewer_name",actor.username());result.put("review_comment",comment);return result;
  }

  private void applyChange(Map<String,Object> request,SessionUser reviewer){
    String resource=String.valueOf(request.get("resource_type")),operation=String.valueOf(request.get("operation"));List<String> fields=fields(resource);
    Long id=request.get("resource_id")==null?null:((Number)request.get("resource_id")).longValue();
    Map<String,Object> before=readMap((String)request.get("before_data")),after=readMap((String)request.get("after_data"));
    if("CREATE".equals(operation)){
      List<Object> values=new ArrayList<>();for(String field:fields)values.add(after.get(field));
      String sql="INSERT INTO "+table(resource)+"("+String.join(",",fields)+") VALUES("+String.join(",",java.util.Collections.nCopies(fields.size(),"?"))+")";
      KeyHolder keys=new GeneratedKeyHolder();db.update(connection->{var ps=connection.prepareStatement(sql,java.sql.Statement.RETURN_GENERATED_KEYS);for(int i=0;i<values.size();i++)ps.setObject(i+1,values.get(i));return ps;},keys);
      Number generated=keys.getKey();if(generated==null)throw new IllegalStateException("审批通过但未能创建资料");id=generated.longValue();
      if(List.of("product","partner","warehouse").contains(resource)&&after.get("dept_id")!=null&&!String.valueOf(after.get("dept_id")).isBlank())db.update("UPDATE "+table(resource)+" SET dept_id=? WHERE id=?",Long.valueOf(String.valueOf(after.get("dept_id"))),id);db.update("UPDATE master_data_change_request SET resource_id=? WHERE id=?",id,request.get("id"));
      audit(reviewer.id(),"MASTER_DATA_CREATE",resource,id,String.valueOf(request.get("request_no")));
    }else{
      if(id==null)throw new IllegalStateException("变更申请缺少资料编号");
      Map<String,Object> current=db.queryForMap("SELECT "+String.join(",",fields)+" FROM "+table(resource)+" WHERE id=?",id);
      if(!sameSnapshot(before,current))throw new IllegalArgumentException("原资料在申请后已变化，请驳回此申请并重新提交，避免覆盖他人修改");
      if("DELETE".equals(operation)){
        Long references=referencedCount(resource,id);if(references!=null&&references>0)throw new IllegalArgumentException("该资料已被库存或业务单据引用，不能删除");
        db.update("DELETE FROM "+table(resource)+" WHERE id=?",id);
      }else{
        String set=String.join(",",fields.stream().map(field->field+"=?").toList());List<Object> values=new ArrayList<>();for(String field:fields)values.add(after.get(field));values.add(id);
        if("department".equals(resource))assertDepartmentParent(id,after.get("parent_id")==null||String.valueOf(after.get("parent_id")).isBlank()?null:Long.valueOf(String.valueOf(after.get("parent_id"))));
        db.update("UPDATE "+table(resource)+" SET "+set+" WHERE id=?",values.toArray());
      }
      audit(reviewer.id(),"MASTER_DATA_"+operation,resource,id,String.valueOf(request.get("request_no")));
    }
  }

  /** 校验上级部门存在，且不会把部门挂到自己或自己的下级之下（防止形成环）。 */
  public void assertDepartmentParent(Long id,Long parentId){
    if(parentId==null)return;
    Integer exists=db.queryForObject("SELECT COUNT(*) FROM department WHERE id=?",Integer.class,parentId);
    if(exists==null||exists==0)throw new IllegalArgumentException("上级部门不存在");
    if(id==null)return;
    if(id.equals(parentId))throw new IllegalArgumentException("上级部门不能是自己");
    Long cursor=parentId;
    for(int i=0;i<64&&cursor!=null;i++){
      if(cursor.equals(id))throw new IllegalArgumentException("不能把部门移动到自己的下级部门之下");
      List<Long> up=db.queryForList("SELECT parent_id FROM department WHERE id=?",Long.class,cursor);
      cursor=up.isEmpty()?null:up.get(0);
    }
  }
  private boolean canReview(SessionUser actor,Map<String,Object> request){
    if(((Number)request.get("requester_id")).longValue()==actor.id())return false;
    return org.canApprove(actor,((Number)request.get("requester_id")).longValue());
  }
  private boolean hasApprovalPermission(SessionUser actor){return "ADMIN".equals(actor.role())||permissions.has(actor,"approval:view")||permissions.has(actor,"master_data:approve")||permissions.has(actor,"approval:approve")||permissions.has(actor,"approval:reject");}
  private List<String> fields(String resource){List<String> result=FIELDS.get(resource);if(result==null)throw new IllegalArgumentException("不支持的资料类型");return result;}
  private String write(Object value){try{return mapper.writeValueAsString(value);}catch(Exception e){throw new IllegalStateException("无法保存变更内容",e);}}
  private Map<String,Object> readMap(String value){if(value==null||value.isBlank())return Map.of();try{return mapper.readValue(value,new TypeReference<LinkedHashMap<String,Object>>(){});}catch(Exception e){throw new IllegalStateException("资料变更记录格式错误",e);}}
  private boolean sameSnapshot(Map<String,Object> before,Map<String,Object> current){for(Map.Entry<String,Object> entry:before.entrySet()){Object left=entry.getValue(),right=current.get(entry.getKey());if(left instanceof Number&&right instanceof Number){if(new BigDecimal(left.toString()).compareTo(new BigDecimal(right.toString()))!=0)return false;}else if(!Objects.equals(left==null?null:String.valueOf(left),right==null?null:String.valueOf(right)))return false;}return true;}
  private Long referencedCount(String resource,long id){String sql=switch(resource){case "product"->"SELECT (SELECT COUNT(*) FROM order_item WHERE product_id=?)+(SELECT COUNT(*) FROM inventory_batch WHERE product_id=?)";case "partner"->"SELECT COUNT(*) FROM biz_order WHERE partner_id=?";case "department"->"SELECT (SELECT COUNT(*) FROM department WHERE parent_id=?)+(SELECT COUNT(*) FROM sys_user WHERE dept_id=?)";default->"SELECT (SELECT COUNT(*) FROM biz_order WHERE warehouse_id=?)+(SELECT COUNT(*) FROM inventory_balance WHERE warehouse_id=?)";};return "partner".equals(resource)?db.queryForObject(sql,Long.class,id):db.queryForObject(sql,Long.class,id,id);}
  private Object blankToNull(String value){return value==null||value.isBlank()?null:value;}
  private void audit(long userId,String action,String resource,long id,String detail){auditLogger.log(userId,action,"MASTER_CHANGE".equals(resource)?resource:resource,id,detail);}
  private void notifyRole(String role,String title,String content,String type,long ref){db.update("INSERT INTO notification(user_id,title,content,type,ref_id) SELECT id,?,?,?,? FROM sys_user WHERE role=? AND status=1",title,content,type,ref,role);}
  private void notifyUser(long userId,String title,String content,String type,long ref){db.update("INSERT INTO notification(user_id,title,content,type,ref_id) VALUES(?,?,?,?,?)",userId,title,content,type,ref);}
}
