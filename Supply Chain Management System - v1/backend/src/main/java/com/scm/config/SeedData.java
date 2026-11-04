package com.scm.config;

import java.math.BigDecimal;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class SeedData implements CommandLineRunner {
  private final JdbcTemplate db; private final PasswordEncoder encoder;
  public SeedData(JdbcTemplate db, PasswordEncoder encoder){this.db=db;this.encoder=encoder;}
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
    ensureOrderItemColumn("shipped_qty", "DECIMAL(18,3) NOT NULL DEFAULT 0");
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
    seedDepartments();
    Integer demoFlag=db.queryForObject("SELECT COUNT(*) FROM role_permission_migration WHERE migration_key='demo-no-force-change-v1'",Integer.class);
    if(demoFlag==null||demoFlag==0){db.update("UPDATE sys_user SET must_change_password=0 WHERE username IN ('admin','manager','operator')");db.update("INSERT IGNORE INTO role_permission_migration(migration_key) VALUES('demo-no-force-change-v1')");}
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
  private void ensureUserColumn(String name,String definition){Integer n=db.queryForObject("SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='sys_user' AND COLUMN_NAME=?",Integer.class,name);if(n==null||n==0)db.execute("ALTER TABLE sys_user ADD COLUMN "+name+" "+definition);}
  private void seedDepartments(){
    Integer n=db.queryForObject("SELECT COUNT(*) FROM department",Integer.class);if(n!=null&&n>0)return;
    db.update("INSERT INTO department(code,name,parent_id,sort_no,remark,status) VALUES('HQ','澄链总部',NULL,0,'集团总部',1)");
    long hq=db.queryForObject("SELECT id FROM department WHERE code='HQ'",Long.class);
    String[][] kids={{"OPS","运营管理部","1"},{"PUR","采购部","2"},{"SAL","销售部","3"},{"WMS","仓储物流部","4"}};
    for(String[] k:kids)db.update("INSERT INTO department(code,name,parent_id,sort_no,status) VALUES(?,?,?,?,1)",k[0],k[1],hq,Integer.parseInt(k[2]));
    long wms=db.queryForObject("SELECT id FROM department WHERE code='WMS'",Long.class);
    db.update("INSERT INTO department(code,name,parent_id,sort_no,status) VALUES('WMS-SH','上海仓储组',?,1,1)",wms);
    db.update("UPDATE sys_user SET dept_id=(SELECT id FROM department WHERE code='HQ') WHERE username='admin' AND dept_id IS NULL");
    db.update("UPDATE sys_user SET dept_id=(SELECT id FROM department WHERE code='OPS') WHERE username='manager' AND dept_id IS NULL");
    db.update("UPDATE sys_user SET dept_id=(SELECT id FROM department WHERE code='PUR') WHERE username='operator' AND dept_id IS NULL");
  }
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
