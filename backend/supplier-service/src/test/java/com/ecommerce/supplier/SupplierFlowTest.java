package com.ecommerce.supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ecommerce.common.mq.MessageEnvelope;
import com.ecommerce.common.mq.OrderStatusChangedMessage;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 供应商子系统核心流程测试（H2 MySQL 兼容模式，无外部依赖，CI 可跑）。
 * 覆盖：库存查询/出入库/乐观锁防超卖、SKU 维护规则、采购单接单/部分接单/拒单/派送与订单事件。
 */
@SpringBootTest(classes = SupplierFlowTest.Config.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:supplier;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.flyway.enabled=false"})
@AutoConfigureMockMvc
class SupplierFlowTest {
    @Configuration
    @EnableAutoConfiguration
    @Import({SupplierInventory.class, SupplierOrderDesk.class, StockLedger.class, SupplierErrors.class})
    static class Config {
        @Bean DomainEventPublisher publisher() {
            return new RecordingPublisher();
        }
    }

    /** 记录发布的事件，供断言订单状态流转消息。 */
    static class RecordingPublisher implements DomainEventPublisher {
        final List<MessageEnvelope<?>> published = new CopyOnWriteArrayList<>();

        @Override
        public void publish(MessageEnvelope<?> envelope) {
            published.add(envelope);
        }

        List<OrderStatusChangedMessage> orderEvents(String orderNo) {
            return published.stream()
                    .filter(e -> e.payload() instanceof OrderStatusChangedMessage)
                    .map(e -> (OrderStatusChangedMessage) e.payload())
                    .filter(m -> m.orderNo().equals(orderNo))
                    .toList();
        }
    }

    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired RecordingPublisher publisher;

    void prepareSchema() throws Exception {
        db.execute("drop all objects");
        String schema = Files.readString(Path.of("../app/src/main/resources/db/migration/V1__init_schema.sql"))
                .replaceAll(" ENGINE=.*?;", ";").replaceAll(" COMMENT '[^']*'", "");
        for (String sql : schema.split(";")) {
            if (!sql.isBlank()) db.execute(sql);
        }
    }

    @BeforeEach
    void init() throws Exception {
        prepareSchema();
        db.update("insert into t_inventory_sku(sku, product_name, category, unit_price, available_stock, safety_stock) values"
                + "('A','Book A','book',19.90,8,10),('B','Book B','book',19.90,0,10),('C','Cup','home',0.10,10,5)");
    }

    JsonNode call(MockHttpServletRequestBuilder req, Object body, int status) throws Exception {
        var result = mvc.perform(req.header("X-Operator", "tester")
                        .contentType("application/json")
                        .content(json.writeValueAsBytes(body == null ? Map.of() : body)))
                .andExpect(status().is(status)).andReturn().getResponse();
        return json.readTree(result.getContentAsByteArray()).path("data");
    }

    void seedOpenOrder(String orderNo, String sku) {
        db.update("insert into t_user(username, password_hash, email) values (?, 'x', ?)",
                "u" + UUID.randomUUID(), "u@example.test");
        Long userId = db.queryForObject("select max(id) from t_user", Long.class);
        db.update("insert into t_order(order_no, user_id, total_amount, status, shipping_address, idempotency_key) "
                + "values (?, ?, 1.00, 'PAID', 'addr', ?)", orderNo, userId, "K" + orderNo);
        db.update("insert into t_order_item(order_no, sku, product_name, unit_price, quantity, subtotal) "
                + "values (?, ?, 'x', 1.00, 1, 1.00)", orderNo, sku);
    }

    @Test
    void listFilterAndLowStockFlag() throws Exception {
        JsonNode all = call(get("/api/supplier/inventory"), null, 200);
        assertThat(all.size()).isEqualTo(3);
        JsonNode cup = call(get("/api/supplier/inventory").param("keyword", "Cup"), null, 200);
        assertThat(cup.size()).isEqualTo(1);
        assertThat(cup.get(0).get("sku").asText()).isEqualTo("C");
        assertThat(cup.get(0).get("low").asBoolean()).isFalse();    // C 库存 10 > 预警值 5
        JsonNode bySku = call(get("/api/supplier/inventory").param("keyword", "Book"), null, 200);
        assertThat(bySku.size()).isEqualTo(2);
        assertThat(bySku.get(0).get("low").asBoolean()).isTrue();   // A 库存 8 <= 预警值 10
        assertThat(bySku.get(1).get("low").asBoolean()).isTrue();   // B 库存 0 <= 预警值 10
    }

    @Test
    void stockInAndOutWithValidation() throws Exception {
        JsonNode in = call(post("/api/supplier/inventory/A/stock-in"), Map.of("quantity", 5), 200);
        assertThat(in.get("afterStock").asInt()).isEqualTo(13);
        assertThat(db.queryForObject("select delta from t_inventory_log where sku='A'", Integer.class)).isEqualTo(5);

        call(post("/api/supplier/inventory/A/stock-in"), Map.of("quantity", 0), 400);
        call(post("/api/supplier/inventory/Z/stock-in"), Map.of("quantity", 1), 404);

        // 超卖被拒，库存与版本号都不变
        int versionBefore = db.queryForObject("select version from t_inventory_sku where sku='A'", Integer.class);
        call(post("/api/supplier/inventory/A/stock-out"), Map.of("quantity", 100), 400);
        assertThat(db.queryForObject("select available_stock from t_inventory_sku where sku='A'", Integer.class)).isEqualTo(13);
        assertThat(db.queryForObject("select version from t_inventory_sku where sku='A'", Integer.class)).isEqualTo(versionBefore);

        JsonNode out = call(post("/api/supplier/inventory/A/stock-out"), Map.of("quantity", 3, "reason", "盘点损耗"), 200);
        assertThat(out.get("afterStock").asInt()).isEqualTo(10);
        assertThat(ledgerDeltas("A")).containsExactly(5, -3);
    }

    private List<Integer> ledgerDeltas(String sku) {
        return db.queryForList("select delta from t_inventory_log where sku=? order by id", Integer.class, sku);
    }

    @Test
    void createUpdateAndDuplicateNameRules() throws Exception {
        JsonNode created = call(post("/api/supplier/inventory"),
                Map.of("sku", "D", "name", "Desk D", "category", "home", "price", 50.00, "stock", 0, "safetyStock", 5), 200);
        assertThat(created.get("afterStock").asInt()).isEqualTo(0);
        assertThat(call(get("/api/supplier/inventory"), null, 200).size()).isEqualTo(4);

        call(post("/api/supplier/inventory"),
                Map.of("sku", "D2", "name", "Desk D", "category", "home", "price", 1, "stock", 0), 409); // 重名
        call(post("/api/supplier/inventory"),
                Map.of("sku", "D", "name", "Other", "category", "home", "price", 1, "stock", 0), 409);   // 重码
        call(post("/api/supplier/inventory"),
                Map.of("sku", "E", "name", "Bad Price", "category", "home", "price", 0, "stock", 0), 400); // 非法单价

        JsonNode updated = call(put("/api/supplier/inventory/D"),
                Map.of("name", "Desk D2", "category", "office", "price", 55.00, "safetyStock", 3), 200);
        assertThat(updated.get("name").asText()).isEqualTo("Desk D2");
        call(put("/api/supplier/inventory/D"), Map.of("name", "Book A", "category", "home", "price", 1), 409);
    }

    @Test
    void deleteRulesProtectOpenOrdersAndAuditTrail() throws Exception {
        call(post("/api/supplier/inventory"),
                Map.of("sku", "D", "name", "Desk D", "category", "home", "price", 10.00, "stock", 0), 200);
        call(delete("/api/supplier/inventory/D"), null, 200); // 无订单、无流水 → 可删

        call(post("/api/supplier/inventory"),
                Map.of("sku", "E", "name", "Earpod E", "category", "home", "price", 10.00, "stock", 0), 200);
        seedOpenOrder("O-OPEN", "E");
        call(delete("/api/supplier/inventory/E"), null, 400); // 有未完成订单 → 禁止删除

        call(post("/api/supplier/inventory"),
                Map.of("sku", "F", "name", "Fan F", "category", "home", "price", 10.00, "stock", 5), 200);
        call(delete("/api/supplier/inventory/F"), null, 409); // 有库存流水（初始库存留痕）→ 禁止删除
    }

    @Test
    void purchaseOrderAcceptPartialRejectAndDeliver() throws Exception {
        Map<String, Object> po1 = Map.of(
                "purchaseOrderNo", "PO-1", "orderNo", "O-1", "supplierId", 7,
                "customerName", "顾客甲", "shippingAddress", "上海", "expectedArrivalAt", "2027-01-10T00:00:00Z",
                "items", List.of(
                        Map.of("sku", "A", "productName", "Book A", "unitPrice", 19.90, "quantity", 3),
                        Map.of("sku", "B", "productName", "Book B", "unitPrice", 19.90, "quantity", 2)));
        call(post("/api/supplier/orders/inbound"), po1, 200);

        // 数据隔离：别的供应商看不到
        assertThat(call(get("/api/supplier/orders").param("supplierId", "99"), null, 200).size()).isZero();
        assertThat(call(get("/api/supplier/orders").param("supplierId", "7"), null, 200).size()).isEqualTo(1);

        JsonNode accept = call(post("/api/supplier/orders/PO-1/accept"), null, 200);
        assertThat(accept.get("status").asText()).isEqualTo("PARTIAL_ACCEPTED"); // B 无库存 → 部分接单
        assertThat(db.queryForObject("select available_stock from t_inventory_sku where sku='A'", Integer.class)).isEqualTo(5);
        assertThat(publisher.orderEvents("O-1")).hasSize(1);
        assertThat(publisher.orderEvents("O-1").get(0).toStatus().name()).isEqualTo("SUPPLIER_ACCEPTED");

        call(post("/api/supplier/orders/PO-1/accept"), null, 409); // 不能重复接单

        Map<String, Object> po2 = Map.of(
                "purchaseOrderNo", "PO-2", "orderNo", "O-2", "supplierId", 7,
                "customerName", "顾客乙", "shippingAddress", "北京",
                "items", List.of(Map.of("sku", "B", "productName", "Book B", "unitPrice", 19.90, "quantity", 1)));
        call(post("/api/supplier/orders/inbound"), po2, 200);
        JsonNode rejected = call(post("/api/supplier/orders/PO-2/accept"), null, 200);
        assertThat(rejected.get("status").asText()).isEqualTo("REJECTED"); // 全部缺货 → 拒单退回商店
        assertThat(publisher.orderEvents("O-2").get(0).toStatus().name()).isEqualTo("STORE_ACCEPTED");

        JsonNode shipped = call(post("/api/supplier/orders/PO-1/deliver"),
                Map.of("logisticsCompany", "顺丰", "trackingNo", "SF123"), 200);
        assertThat(shipped.get("status").asText()).isEqualTo("SHIPPED");
        assertThat(shipped.get("trackingNo").asText()).isEqualTo("SF123");
        OrderStatusChangedMessage delivered = publisher.orderEvents("O-1").stream()
                .filter(e -> e.toStatus().name().equals("DELIVERED")).findFirst().orElseThrow();
        assertThat(delivered.trackingNo()).isEqualTo("SF123");

        call(post("/api/supplier/orders/PO-1/deliver"), Map.of("logisticsCompany", "顺丰", "trackingNo", "SF999"), 409);
        call(post("/api/supplier/orders/PO-1/deliver"), Map.of("logisticsCompany", "顺丰"), 400); // 缺运单号
    }
}
