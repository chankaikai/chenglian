package com.scm;

import static org.junit.jupiter.api.Assertions.*;

import com.scm.security.SessionUser;
import com.scm.service.ScmService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 集成测试：需要可连接的 MySQL（沿用 application.yml 的数据源或 SPRING_DATASOURCE_* 环境变量）。
 * 默认跳过，运行方式：SCM_IT=1 mvn test
 * 测试在自建的独立商品与仓库上操作，不依赖也不改动演示数据的库存数量。
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "SCM_IT", matches = "1")
class InventoryFlowIT {
  @Autowired ScmService service;
  @Autowired JdbcTemplate db;
  SessionUser admin, manager, operator;
  long supplier, customer, warehouse, product;

  @BeforeEach void setUp() {
    admin = service.activeUser(id("admin"));
    manager = service.activeUser(id("manager"));
    operator = service.activeUser(id("operator"));
    String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    db.update("INSERT INTO warehouse(code,name,address,status) VALUES(?,?,?,1)", "T-WH-" + tag, "测试仓" + tag, "测试");
    warehouse = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    db.update("INSERT INTO product(code,name,category,unit,purchase_price,sale_price,safety_stock,status) VALUES(?,?,?,?,10,20,0,1)", "T-SKU-" + tag, "测试商品" + tag, "测试", "件");
    product = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    supplier = db.queryForObject("SELECT id FROM partner WHERE type='SUPPLIER' AND status=1 ORDER BY id LIMIT 1", Long.class);
    customer = db.queryForObject("SELECT id FROM partner WHERE type='CUSTOMER' AND status=1 ORDER BY id LIMIT 1", Long.class);
  }

  long id(String username) { return db.queryForObject("SELECT id FROM sys_user WHERE username=?", Long.class, username); }
  long num(Object o) { return ((Number) o).longValue(); }

  Map<String, Object> order(String type, long partner, int qty) {
    return service.createOrder(operator, Map.of("partnerId", partner, "warehouseId", warehouse, "remark", "IT",
        "items", List.of(Map.of("productId", product, "quantity", qty))), type);
  }
  /** 采购 qty 件并全部入库，用于准备库存。 */
  void stockIn(int qty) {
    Map<String, Object> po = order("PURCHASE", supplier, qty);
    long poId = num(po.get("id"));
    service.submit(operator, poId);
    service.approve(manager, poId, true, "ok");
    service.receive(operator, Map.of("orderId", poId, "items", List.of(Map.of("productId", product, "quantity", qty))), "IT-" + UUID.randomUUID());
  }
  BigDecimal balance() {
    return db.queryForObject("SELECT COALESCE(SUM(quantity),0) FROM inventory_balance WHERE warehouse_id=? AND product_id=?", BigDecimal.class, warehouse, product);
  }
  Map<String, Object> approvedSale(int qty) {
    Map<String, Object> so = order("SALE", customer, qty);
    long id = num(so.get("id"));
    service.submit(operator, id);
    return service.approve(manager, id, true, "ok");
  }

  @Test void approvedSaleReservesStockAndBlocksSecondOrder() {
    stockIn(10);
    approvedSale(6);
    Map<String, Object> second = order("SALE", customer, 6);
    service.submit(operator, num(second.get("id")));
    IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> service.approve(manager, num(second.get("id")), true, "ok"));
    assertTrue(e.getMessage().contains("库存不足"));
    assertEquals(0, balance().compareTo(BigDecimal.TEN), "预留不应改变账面库存");
  }

  @Test void cancelReleasesReservation() {
    stockIn(10);
    Map<String, Object> first = approvedSale(8);
    service.cancel(operator, num(first.get("id")));
    approvedSale(8); // 预留已释放，应能再次批准
  }

  @Test void receiptOverOrderedQuantityRollsBack() {
    Map<String, Object> po = order("PURCHASE", supplier, 5);
    long poId = num(po.get("id"));
    service.submit(operator, poId);
    service.approve(manager, poId, true, "ok");
    assertThrows(IllegalArgumentException.class, () -> service.receive(operator,
        Map.of("orderId", poId, "items", List.of(Map.of("productId", product, "quantity", 6))), "IT-" + UUID.randomUUID()));
    assertEquals(0, balance().compareTo(BigDecimal.ZERO));
  }

  @Test void replayedIdempotencyKeyDoesNotDoubleReceive() {
    Map<String, Object> po = order("PURCHASE", supplier, 5);
    long poId = num(po.get("id"));
    service.submit(operator, poId);
    service.approve(manager, poId, true, "ok");
    String key = "IT-" + UUID.randomUUID();
    Map<String, Object> body = Map.of("orderId", poId, "items", List.of(Map.of("productId", product, "quantity", 3)));
    service.receive(operator, body, key);
    service.receive(operator, body, key);
    assertEquals(0, balance().compareTo(new BigDecimal("3")));
  }

  @Test void shipConsumesOldestBatchFirst() {
    stockIn(4);
    stockIn(6);
    Map<String, Object> so = approvedSale(5);
    service.ship(operator, Map.of("orderId", num(so.get("id"))), "IT-" + UUID.randomUUID());
    List<BigDecimal> left = db.queryForList("SELECT quantity FROM inventory_batch WHERE warehouse_id=? AND product_id=? ORDER BY inbound_date,id", BigDecimal.class, warehouse, product);
    assertEquals(0, left.get(0).compareTo(BigDecimal.ZERO), "最早批次应先出完");
    assertEquals(0, left.get(1).compareTo(new BigDecimal("5")));
    assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM stock_reservation WHERE order_id=? AND status='ACTIVE'", Integer.class, so.get("id")));
  }

  @Test void operatorCannotApproveOwnOrder() {
    Map<String, Object> so = order("SALE", customer, 1);
    service.submit(operator, num(so.get("id")));
    assertThrows(RuntimeException.class, () -> service.approve(operator, num(so.get("id")), true, "x"));
  }

  @Test void passwordResetInvalidatesOldTokens() {
    long uid = id("operator");
    int before = service.tokenVersion(uid);
    service.resetUserPassword(admin, uid, Map.of("password", "Operator@123", "forceChange", false));
    assertEquals(before + 1, service.tokenVersion(uid), "重置密码应使旧令牌版本号递增");
  }
}
