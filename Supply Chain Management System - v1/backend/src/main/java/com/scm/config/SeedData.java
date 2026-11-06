package com.scm.config;

import java.math.BigDecimal;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class SeedData implements CommandLineRunner {
  private final JdbcTemplate db; private final PasswordEncoder encoder; private final com.scm.service.PublicIdService publicIds; private final com.scm.service.ChatService chat;
  public SeedData(JdbcTemplate db, PasswordEncoder encoder, com.scm.service.PublicIdService publicIds, com.scm.service.ChatService chat){this.db=db;this.encoder=encoder;this.publicIds=publicIds;this.chat=chat;}
  @Override public void run(String... args) {
    ensureUserColumn("phone", "VARCHAR(30) NULL");
    ensureUserColumn("employee_no", "VARCHAR(40) NULL");
    ensureUserColumn("id_card", "VARCHAR(30) NULL");
    ensureUserColumn("avatar_url", "MEDIUMTEXT NULL");
    ensureUserColumn("must_change_password", "TINYINT NOT NULL DEFAULT 0");
    ensureUserColumn("token_version", "INT NOT NULL DEFAULT 0");
    ensureUserColumn("dept_id", "BIGINT NULL");
    ensureUserColumn("public_id", "VARCHAR(20) NULL");
    ensureUserColumn("job_title", "VARCHAR(50) NULL");
    ensureUserColumn("remark", "VARCHAR(200) NULL");
    ensureUserColumn("session_id", "VARCHAR(40) NULL");
    ensureUserColumn("role_code", "VARCHAR(30) NULL");
    ensureUserColumn("public_id_key", "VARCHAR(20) NULL");
    ensureUserColumn("public_id_changed_at", "DATETIME NULL");
    Integer pidIdx=db.queryForObject("SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='sys_user' AND INDEX_NAME='uk_user_public_id_key'",Integer.class);
    if(pidIdx==null||pidIdx==0)db.execute("CREATE UNIQUE INDEX uk_user_public_id_key ON sys_user(public_id_key)");
    ensureDepartmentColumn("manager_id", "BIGINT NULL");
    ensureDepartmentColumn("biz_type", "VARCHAR(20) NOT NULL DEFAULT 'GENERAL'");
    ensureOrderItemColumn("shipped_qty", "DECIMAL(18,3) NOT NULL DEFAULT 0");
    ensureIndex("biz_order","idx_order_created","created_at,id");
    ensureIndex("biz_order","idx_order_status_created","status,created_at");
    ensureIndex("biz_order","idx_order_creator_created","created_by,created_at");
    ensureIndex("stock_movement","idx_movement_created","created_at,id");
    ensureIndex("audit_log","idx_audit_created","created_at,id");
    ensureIndex("audit_log","idx_audit_user","user_id");
    ensureIndex("master_data_change_request","idx_master_change_requester","requester_id,created_at");
    ensureIndex("sys_user","idx_user_phone","phone");
    seedRolePermissions();
    // One-time upgrade for existing databases; later template edits remain authoritative.
    Integer managerAccessMigrated=db.queryForObject("SELECT COUNT(*) FROM role_permission_migration WHERE migration_key='manager-user-workspace-v1'",Integer.class);
    if(managerAccessMigrated==null||managerAccessMigrated==0){
      db.update("INSERT IGNORE INTO role_permission(role,permission_code) VALUES('MANAGER','user:view'),('MANAGER','user:assign_role')");
      db.update("INSERT IGNORE INTO role_permission_migration(migration_key) VALUES('manager-user-workspace-v1')");
    }
    Integer deptMigrated=db.queryForObject("SELECT COUNT(*) FROM role_permission_migration WHERE migration_key='department-v1'",Integer.class);
    if(deptMigrated==null||deptMigrated==0){
      db.update("INSERT IGNORE INTO role_permission(role,permission_code) VALUES('MANAGER','department:view')");
      db.update("INSERT IGNORE INTO role_permission_migration(migration_key) VALUES('department-v1')");
    }
    Integer splitMigrated=db.queryForObject("SELECT COUNT(*) FROM role_permission_migration WHERE migration_key='perm-split-v1'",Integer.class);
    if(splitMigrated==null||splitMigrated==0){
      // 原来拥有“批准”或“导出”的角色，升级后保持同样的能力，不会突然不能审批
      db.update("INSERT IGNORE INTO role_permission(role,permission_code) SELECT role,'purchase:approve' FROM role_permission WHERE permission_code='approval:approve'");
      db.update("INSERT IGNORE INTO role_permission(role,permission_code) SELECT role,'sale:approve' FROM role_permission WHERE permission_code='approval:approve'");
      db.update("INSERT IGNORE INTO role_permission(role,permission_code) SELECT role,'master_data:approve' FROM role_permission WHERE permission_code='approval:approve'");
      for(String code:java.util.List.of("purchase:export","sale:export","inventory:export"))db.update("INSERT IGNORE INTO role_permission(role,permission_code) SELECT role,? FROM role_permission WHERE permission_code='report:export'",code);
      for(String code:java.util.List.of("department:view","department:create","department:edit","department:delete","department:member_add","department:member_edit","department:member_move","department:member_remove"))db.update("INSERT IGNORE INTO role_permission(role,permission_code) VALUES('MANAGER',?)",code);
      for(String role:java.util.List.of("MANAGER","OPERATOR"))for(String code:java.util.List.of("chat:view","chat:send","chat:download","chat:favorite"))db.update("INSERT IGNORE INTO role_permission(role,permission_code) VALUES(?,?)",role,code);
      db.update("INSERT IGNORE INTO role_permission_migration(migration_key) VALUES('perm-split-v1')");
    }
    Integer masterChangeMigrated=db.queryForObject("SELECT COUNT(*) FROM role_permission_migration WHERE migration_key='manager-master-data-change-v1'",Integer.class);
    if(masterChangeMigrated==null||masterChangeMigrated==0){
      for(String code:java.util.List.of("product:create","product:edit","product:delete","product:enable","partner:create","partner:edit","partner:delete","partner:enable","warehouse:create","warehouse:edit","warehouse:delete","warehouse:enable"))db.update("INSERT IGNORE INTO role_permission(role,permission_code) VALUES('MANAGER',?)",code);
      db.update("INSERT IGNORE INTO role_permission_migration(migration_key) VALUES('manager-master-data-change-v1')");
    }
    seedUser("admin","Admin@123","系统管理员","ADMIN");
    seedUser("manager","Manager@123","运营经理","MANAGER");
    seedUser("operator","Operator@123","业务专员","OPERATOR");
    publicIds.backfill();
    seedDepartments();
    Integer bizMig=db.queryForObject("SELECT COUNT(*) FROM role_permission_migration WHERE migration_key='biz-type-v1'",Integer.class);
    if(bizMig==null||bizMig==0){
      db.update("UPDATE department SET biz_type='WAREHOUSE' WHERE code='CK' OR code LIKE 'CK-%' OR name LIKE '%仓%'");
      db.update("UPDATE department SET biz_type='PURCHASE' WHERE code='CG' OR code LIKE 'CG-%' OR name LIKE '%采购%'");
      db.update("UPDATE department SET biz_type='SALES' WHERE code='XS' OR code LIKE 'XS-%' OR name LIKE '%销售%'");
      db.update("UPDATE department SET biz_type='GENERAL' WHERE code='DEFAULT'");
      db.update("INSERT IGNORE INTO role_permission_migration(migration_key) VALUES('biz-type-v1')");
    }
    Integer chatMig=db.queryForObject("SELECT COUNT(*) FROM role_permission_migration WHERE migration_key='chat-v1'",Integer.class);
    if(chatMig==null||chatMig==0){
      for(String r:new String[]{"MANAGER","OPERATOR"})for(String c:new String[]{"chat:view","chat:send","chat:download","chat:favorite"})db.update("INSERT IGNORE INTO role_permission(role,permission_code) VALUES(?,?)",r,c);
      db.update("INSERT IGNORE INTO role_permission_migration(migration_key) VALUES('chat-v1')");
    }
    Integer mailMig=db.queryForObject("SELECT COUNT(*) FROM role_permission_migration WHERE migration_key='mail-v1'",Integer.class);
    if(mailMig==null||mailMig==0){
      for(String r:new String[]{"MANAGER","OPERATOR"})for(String c:new String[]{"mail:view","mail:reply"})db.update("INSERT IGNORE INTO role_permission(role,permission_code) VALUES(?,?)",r,c);
      db.update("INSERT IGNORE INTO role_permission(role,permission_code) VALUES('MANAGER','mail:send')");
      db.update("INSERT IGNORE INTO role_permission_migration(migration_key) VALUES('mail-v1')");
    }
    Integer cloudMig=db.queryForObject("SELECT COUNT(*) FROM role_permission_migration WHERE migration_key='cloud-v1'",Integer.class);
    if(cloudMig==null||cloudMig==0){
      for(String r:new String[]{"MANAGER","OPERATOR"})db.update("INSERT IGNORE INTO role_permission(role,permission_code) VALUES(?,?)",r,"cloud:view");
      db.update("INSERT IGNORE INTO role_permission_migration(migration_key) VALUES('cloud-v1')");
    }
    ensureColumn("biz_order","ordered_by","BIGINT NULL");
    ensureColumn("biz_order","ordered_at","DATETIME NULL");
    ensureColumn("biz_order","expected_date","DATE NULL");
    ensureColumn("biz_order","close_reason","VARCHAR(200) NULL");
    ensureColumn("order_item","rejected_qty","DECIMAL(18,3) NOT NULL DEFAULT 0");
    ensureColumn("product","spec","VARCHAR(100) NULL");
    ensureColumn("warehouse","capacity","DECIMAL(18,3) NULL");
    ensureColumn("warehouse","storage_type","VARCHAR(50) NULL");
    ensureColumn("warehouse","builder","VARCHAR(100) NULL");
    ensureColumn("product","dept_id","BIGINT NULL");
    ensureColumn("partner","dept_id","BIGINT NULL");
    ensureColumn("warehouse","dept_id","BIGINT NULL");
    Integer flowMig=db.queryForObject("SELECT COUNT(*) FROM role_permission_migration WHERE migration_key='biz-flow-v1'",Integer.class);
    if(flowMig==null||flowMig==0){
      for(String c:new String[]{"product:import","partner:import","warehouse:import","purchase:order","purchase:close","purchase:return","report:export"})db.update("INSERT IGNORE INTO role_permission(role,permission_code) VALUES('MANAGER',?)",c);
      for(String c:new String[]{"purchase:order","purchase:return"})db.update("INSERT IGNORE INTO role_permission(role,permission_code) VALUES('OPERATOR',?)",c);
      db.update("INSERT IGNORE INTO role_permission_migration(migration_key) VALUES('biz-flow-v1')");
    }
    ensureColumn("chat_message","quote_id","BIGINT NULL");
    ensureColumn("chat_member","nickname","VARCHAR(30) NULL");
    ensureColumn("chat_member","remark","VARCHAR(50) NULL");
    ensureColumn("chat_member","pinned","TINYINT NOT NULL DEFAULT 0");
    ensureColumn("chat_member","ann_seen_at","DATETIME NULL");
    ensureColumn("chat_conversation","announcement","TEXT NULL");
    ensureColumn("chat_conversation","announcement_at","DATETIME NULL");
    ensureColumn("chat_conversation","announcement_by","VARCHAR(50) NULL");
    ensureColumn("chat_conversation","avatar_file_id","BIGINT NULL");
    ensureIndex("chat_message","idx_chat_msg_sender","conversation_id,sender_id,status");
    chat.backfill();
    chat.seedDemo();
    Integer demoFlag=db.queryForObject("SELECT COUNT(*) FROM role_permission_migration WHERE migration_key='demo-no-force-change-v1'",Integer.class);
    if(demoFlag==null||demoFlag==0){db.update("UPDATE sys_user SET must_change_password=0 WHERE username IN ('admin','manager','operator')");db.update("INSERT IGNORE INTO role_permission_migration(migration_key) VALUES('demo-no-force-change-v1')");}
    // 演示：按部门业务类型各配一名经理和业务员，便于体验“采购申请→审批→下单→仓储验货入库”的跨部门闭环
    Integer demoBiz=db.queryForObject("SELECT COUNT(*) FROM role_permission_migration WHERE migration_key='biz-demo-users-v1'",Integer.class);
    if(demoBiz==null||demoBiz==0){
      Object[][] demo={{"cg_manager","Purchase@123","采购经理","MANAGER","CG",true},{"cg_clerk","Purchase@123","采购业务员","OPERATOR","CG",false},{"xs_manager","Sales@123","销售经理","MANAGER","XS",true},{"xs_clerk","Sales@123","销售业务员","OPERATOR","XS",false}};
      for(Object[] d:demo){
        Long dept=db.query("SELECT id FROM department WHERE code=?",rs->rs.next()?rs.getLong(1):null,d[4]);if(dept==null)continue;
        seedUser((String)d[0],(String)d[1],(String)d[2],(String)d[3]);
        Long uid=db.query("SELECT id FROM sys_user WHERE username=?",rs->rs.next()?rs.getLong(1):null,d[0]);if(uid==null)continue;
        db.update("INSERT IGNORE INTO user_department(user_id,dept_id) VALUES(?,?)",uid,dept);
        if((Boolean)d[5])db.update("UPDATE department SET manager_id=? WHERE id=?",uid,dept);
      }
      db.update("INSERT IGNORE INTO role_permission_migration(migration_key) VALUES('biz-demo-users-v1')");
    }
    Integer count=db.queryForObject("SELECT COUNT(*) FROM inventory_balance",Integer.class);
    if(count!=null&&count==0){
      Long wh=db.queryForObject("SELECT id FROM warehouse WHERE code='WH-SH'",Long.class);
      Long sku1=db.queryForObject("SELECT id FROM product WHERE code='SKU-001'",Long.class);
      Long sku2=db.queryForObject("SELECT id FROM product WHERE code='SKU-002'",Long.class);
      Long sku3=db.queryForObject("SELECT id FROM product WHERE code='SKU-003'",Long.class);
      Long op=db.queryForObject("SELECT id FROM sys_user WHERE username='operator'",Long.class);
      batch(wh,sku1,"DEMO-SENSOR-001",12,op); batch(wh,sku1,"DEMO-SENSOR-002",18,op); batch(wh,sku2,"DEMO-CONTROL-001",14,op); batch(wh,sku3,"DEMO-FASTENER-001",48,op);
    }
  }
  private void ensureColumn(String table,String name,String definition){Integer n=db.queryForObject("SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=? AND COLUMN_NAME=?",Integer.class,table,name);if(n==null||n==0)db.execute("ALTER TABLE "+table+" ADD COLUMN "+name+" "+definition);}
  private void ensureUserColumn(String name,String definition){Integer n=db.queryForObject("SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='sys_user' AND COLUMN_NAME=?",Integer.class,name);if(n==null||n==0)db.execute("ALTER TABLE sys_user ADD COLUMN "+name+" "+definition);}
  /** 演示部门：仓储部（一级）→ 入库组（二级）→ 上海仓储组（三级）。负责人是经理，admin 与 operator 只是成员。 */
  private void seedDepartments(){
    Integer n=db.queryForObject("SELECT COUNT(*) FROM department",Integer.class);
    Long manager=db.query("SELECT id FROM sys_user WHERE username='manager'",rs->rs.next()?rs.getLong(1):null);
    Integer hasCk=db.queryForObject("SELECT COUNT(*) FROM department WHERE code='CK'",Integer.class);
    if(hasCk==null||hasCk==0){
      db.update("INSERT INTO department(code,name,parent_id,manager_id,sort_no,remark,status) VALUES('CK','仓储部',NULL,?,1,'负责仓库收发与库存管理',1)",manager);
      long ck=db.queryForObject("SELECT id FROM department WHERE code='CK'",Long.class);
      db.update("INSERT INTO department(code,name,parent_id,manager_id,sort_no,status) VALUES('CK-RK','入库组',?,?,1,1)",ck,manager);
      long rk=db.queryForObject("SELECT id FROM department WHERE code='CK-RK'",Long.class);
      db.update("INSERT INTO department(code,name,parent_id,manager_id,sort_no,status) VALUES('CK-RK-SH','上海仓储小组',?,?,1,1)",rk,manager);
    }
    if(n==null||n==0){
      db.update("INSERT INTO department(code,name,parent_id,manager_id,sort_no,status) VALUES('YY','运营部',NULL,?,2,1)",manager);
      db.update("INSERT INTO department(code,name,parent_id,manager_id,sort_no,status) VALUES('CG','采购部',NULL,?,3,1)",manager);
      db.update("INSERT INTO department(code,name,parent_id,manager_id,sort_no,status) VALUES('XS','销售部',NULL,?,4,1)",manager);
    }
    // 旧版本留下的没有负责人的部门，统一补上经理，保证“每个部门必须有负责人”
    if(manager!=null)db.update("UPDATE department SET manager_id=? WHERE manager_id IS NULL",manager);
    // 旧版本每个用户只有一个 dept_id，迁移成多对多关系
    db.update("INSERT IGNORE INTO user_department(user_id,dept_id) SELECT id,dept_id FROM sys_user WHERE dept_id IS NOT NULL AND EXISTS (SELECT 1 FROM department d WHERE d.id=sys_user.dept_id)");
    // 默认部门：存放没有部门的人，不可删除、不可停用
    Integer hasDef=db.queryForObject("SELECT COUNT(*) FROM department WHERE code='DEFAULT'",Integer.class);
    if(hasDef==null||hasDef==0){
      Long lead=manager!=null?manager:db.query("SELECT id FROM sys_user WHERE role='ADMIN' ORDER BY id LIMIT 1",rs->rs.next()?rs.getLong(1):null);
      db.update("INSERT INTO department(code,name,parent_id,manager_id,sort_no,remark,status) VALUES('DEFAULT','默认部门',NULL,?,0,'未分配部门的人员会自动放在这里，便于后续调动',1)",lead);
    }
    Long ck=db.query("SELECT id FROM department WHERE code='CK'",rs->rs.next()?rs.getLong(1):null);
    if(ck!=null){
      Integer seeded=db.queryForObject("SELECT COUNT(*) FROM role_permission_migration WHERE migration_key='demo-ck-members-v1'",Integer.class);
      if(seeded==null||seeded==0){
        for(String u:java.util.List.of("admin","manager","operator"))db.update("INSERT IGNORE INTO user_department(user_id,dept_id) SELECT id,? FROM sys_user WHERE username=?",ck,u);
        db.update("INSERT IGNORE INTO role_permission_migration(migration_key) VALUES('demo-ck-members-v1')");
      }
    }
    db.update("INSERT IGNORE INTO user_department(user_id,dept_id) SELECT u.id,(SELECT id FROM department WHERE code='DEFAULT') FROM sys_user u WHERE NOT EXISTS (SELECT 1 FROM user_department x WHERE x.user_id=u.id)");
  }
  private void ensureIndex(String table,String name,String columns){Integer n=db.queryForObject("SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=? AND INDEX_NAME=?",Integer.class,table,name);if(n==null||n==0)db.execute("CREATE INDEX "+name+" ON "+table+"("+columns+")");}
  private void ensureDepartmentColumn(String name,String definition){Integer n=db.queryForObject("SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='department' AND COLUMN_NAME=?",Integer.class,name);if(n==null||n==0)db.execute("ALTER TABLE department ADD COLUMN "+name+" "+definition);}
  private void ensureOrderItemColumn(String name,String definition){Integer n=db.queryForObject("SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='order_item' AND COLUMN_NAME=?",Integer.class,name);if(n==null||n==0)db.execute("ALTER TABLE order_item ADD COLUMN "+name+" "+definition);}
  private void seedRolePermissions(){
    initializeRole("ADMIN",db.queryForList("SELECT permission_code FROM permission",String.class));
    initializeRole("MANAGER",java.util.List.of("dashboard:view","purchase:view","purchase:history","sale:view","sale:history","approval:view","approval:approve","approval:reject","inventory:view","inventory:movement","inventory:warning","product:view","product:create","product:edit","product:delete","product:enable","product:history","partner:view","partner:create","partner:edit","partner:delete","partner:enable","warehouse:view","warehouse:create","warehouse:edit","warehouse:delete","warehouse:enable","notification:view","notification:read","report:view","report:export","user:view","user:assign_role"));
    initializeRole("OPERATOR",java.util.List.of("dashboard:view","purchase:view","purchase:create","purchase:edit","purchase:submit","purchase:cancel","purchase:inbound","purchase:history","sale:view","sale:create","sale:edit","sale:submit","sale:cancel","sale:outbound","sale:history","inventory:view","inventory:movement","inventory:warning","product:view","product:create","product:edit","product:history","partner:view","partner:create","partner:edit","warehouse:view","warehouse:create","warehouse:edit","notification:view","notification:read"));
  }
  private void initializeRole(String role,java.util.List<String> codes){Integer initialized=db.queryForObject("SELECT COUNT(*) FROM role_permission_initialized WHERE role=?",Integer.class,role);if(initialized!=null&&initialized>0)return;db.update("DELETE FROM role_permission WHERE role=?",role);for(String code:codes)db.update("INSERT IGNORE INTO role_permission(role,permission_code) VALUES(?,?)",role,code);db.update("INSERT IGNORE INTO role_permission_initialized(role) VALUES(?)",role);}
  private void seedUser(String username,String raw,String realName,String role){Integer n=db.queryForObject("SELECT COUNT(*) FROM sys_user WHERE username=?",Integer.class,username);if(n==null||n==0)db.update("INSERT INTO sys_user(username,password,real_name,role,status,must_change_password) VALUES(?,?,?,?,1,0)",username,encoder.encode(raw),realName,role);}
  private void batch(long wh,long pid,String no,int qty,long op){db.update("INSERT INTO inventory_batch(warehouse_id,product_id,batch_no,quantity,inbound_date) VALUES(?,?,?, ?,DATE_SUB(NOW(),INTERVAL ? DAY))",wh,pid,no,qty,no.endsWith("001")?10:4);Long batch=db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);db.update("INSERT INTO inventory_balance(warehouse_id,product_id,quantity) VALUES(?,?,?) ON DUPLICATE KEY UPDATE quantity=quantity+VALUES(quantity)",wh,pid,qty);db.update("INSERT INTO stock_movement(movement_no,warehouse_id,product_id,batch_id,quantity,movement_type,operator_id,remark) VALUES(?,?,?,?,?,'IN',?,'演示期初库存')","DEMO-OPENING-"+batch,wh,pid,batch,qty,op);}
}
