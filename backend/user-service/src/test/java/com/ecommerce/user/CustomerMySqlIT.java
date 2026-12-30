package com.ecommerce.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import java.util.*;
import java.util.concurrent.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Explicitly run via src/test/mysql8.py only. Each test has an empty database. */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class CustomerMySqlIT extends CustomerFlowTest {
    @DynamicPropertySource
    static void configureMySql(DynamicPropertyRegistry registry) {
        String prefix = Objects.requireNonNull(System.getenv("CUSTOMER_IT_PREFIX"));
        assertThat(prefix).matches("customerit[0-9a-f]{16}");
        int port = Integer.parseInt(System.getenv("CUSTOMER_IT_PORT"));
        assertThat(port).isBetween(1024,65535);
        String database = prefix + UUID.randomUUID().toString().replace("-", "");
        registry.add("spring.datasource.url", () -> "jdbc:mysql://127.0.0.1:" + port + "/" + database
            + "?createDatabaseIfNotExist=true&serverTimezone=Asia/Shanghai&characterEncoding=UTF-8");
        registry.add("spring.datasource.username", () -> "carttest");
        registry.add("spring.datasource.password", () -> System.getenv("CUSTOMER_IT_PASSWORD"));
        registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
        registry.add("spring.main.banner-mode", () -> "off");
        registry.add("logging.level.root", () -> "WARN");
    }

    @Override void prepareSchema() {
        var source = Objects.requireNonNull(db.getDataSource());
        String version = db.queryForObject("select version()",String.class);
        assertThat(version).startsWith("8.0.");
        assertThat(db.queryForObject("select database()",String.class)).startsWith(System.getenv("CUSTOMER_IT_PREFIX"));
        String v1 = "filesystem:../app/src/main/resources/db/migration";
        String v2 = "classpath:customer";
        var baseline = Flyway.configure().dataSource(source).locations(v1).target("1").load();
        assertThat(baseline.migrate().migrationsExecuted).isOne();
        db.update("insert into t_inventory_sku(sku,product_name,unit_price) values('V1','原有商品',1.00)");
        var upgrade = Flyway.configure().dataSource(source).locations(v1,v2).target("2").load();
        assertThat(upgrade.migrate().migrationsExecuted).isOne();
        upgrade.validate();
        assertThat(upgrade.migrate().migrationsExecuted).isZero();
        assertThat(db.queryForObject("select product_name from t_inventory_sku where sku='V1'",String.class))
            .isEqualTo("原有商品");
        assertThat(db.queryForObject("select count(*) from information_schema.tables where table_schema=database() "
            +"and table_name like 't!_%' escape '!' and engine='InnoDB'",Integer.class)).isEqualTo(12);
        assertThat(db.queryForObject("select count(distinct collation_name) from information_schema.columns "
            +"where table_schema=database() and column_name='sku' and table_name in ('t_cart_item','t_inventory_sku')",
            Integer.class)).isOne();
        db.update("delete from t_inventory_sku where sku='V1'");
        System.out.println("MySQL " + version + " / V1 -> V2 / 12 InnoDB tables / validate + replay OK");
    }

    @Test void rollbackAllLinesAndVersionWhenReceiptFails() throws Exception {
        register();
        call(post("/api/cart/items"),Map.of("sku","A","quantity",1,"version",0),200);
        var batch=Map.of("mergeId",UUID.randomUUID(),"items",List.of(
            Map.of("sku","A","quantity",2), Map.of("sku","C","quantity",1)));
        db.execute("create trigger fail_receipt before insert on t_cart_merge for each row "
            +"signal sqlstate '45000' set message_text='intentional rollback test'");
        call(post("/api/cart/merge"),batch,503);
        assertThat(db.queryForObject("select version from t_cart",Long.class)).isOne();
        assertThat(db.queryForList("select quantity from t_cart_item",Integer.class)).containsExactly(1);
        assertThat(db.queryForObject("select count(*) from t_cart_merge",Integer.class)).isZero();
        db.execute("drop trigger fail_receipt");
        var retry=call(post("/api/cart/merge"),batch,200);
        assertThat(retry.get("version").asInt()).isEqualTo(2);
        assertThat(retry.get("items")).hasSize(2);
        assertThat(retry.get("total").decimalValue()).isEqualByComparingTo("59.80");
        assertThat(db.queryForObject("select sum(i.quantity*g.unit_price) from t_cart_item i "
            +"join t_inventory_sku g on g.sku=i.sku",java.math.BigDecimal.class)).isEqualByComparingTo("59.80");
    }

    @Test void concurrentBatchesAndStaleWrites() throws Exception {
        register();
        int clients=6;
        var pool=Executors.newFixedThreadPool(clients);
        try {
            var start=new CyclicBarrier(clients);
            var merges=new ArrayList<Future<Integer>>();
            for(int i=0;i<clients;i++) merges.add(pool.submit(()->{
                start.await(10,TimeUnit.SECONDS);
                return call(post("/api/cart/merge"),Map.of("mergeId",UUID.randomUUID(),"items",
                    List.of(Map.of("sku","A","quantity",2))),200).get("version").asInt();
            }));
            var versions=new TreeSet<Integer>();
            for(var merge:merges) versions.add(merge.get(20,TimeUnit.SECONDS));
            assertThat(versions).containsExactly(1,2,3,4,5,6);
            assertThat(db.queryForObject("select quantity from t_cart_item",Integer.class)).isEqualTo(8);
            assertThat(db.queryForObject("select count(*) from t_cart_merge",Integer.class)).isEqualTo(clients);
            var gate=new CyclicBarrier(2);
            var writes=new ArrayList<Future<Integer>>();
            for(int qty:List.of(1,3)) writes.add(pool.submit(()->{
                gate.await(10,TimeUnit.SECONDS);
                return mvc.perform(post("/api/cart/items").session(session).header("X-Customer-Request","1")
                    .contentType("application/json").content(json.writeValueAsBytes(
                        Map.of("sku","A","quantity",qty,"version",clients)))).andReturn().getResponse().getStatus();
            }));
            assertThat(List.of(writes.get(0).get(20,TimeUnit.SECONDS),writes.get(1).get(20,TimeUnit.SECONDS)))
                .containsExactlyInAnyOrder(200,409);
            assertThat(db.queryForObject("select version from t_cart",Integer.class)).isEqualTo(7);
        } finally { pool.shutdownNow(); }
    }

    @Test void concurrentDefaultAddressesStayConsistent() throws Exception {
        register();
        int clients=4;
        var pool=Executors.newFixedThreadPool(clients);
        try {
            var start=new CyclicBarrier(clients);
            var tasks=new ArrayList<Future<?>>();
            for(int i=0;i<clients;i++) {
                String recipient="客户"+i;
                tasks.add(pool.submit(()->{
                    start.await(10,TimeUnit.SECONDS);
                    return call(post("/api/me/addresses"),Map.of("recipient",recipient,"phone","13800000000",
                        "region","上海市","detail","浦东新区测试路1号","primary",true),200);
                }));
            }
            for(var task:tasks) task.get(20,TimeUnit.SECONDS);
            assertThat(db.queryForObject("select count(*) from t_user_address",Integer.class)).isEqualTo(clients);
            String selected=db.queryForObject("select recipient from t_user_address where is_default=true",String.class);
            assertThat(db.queryForObject("select default_address from t_user where id=1",String.class)).startsWith(selected);
        } finally { pool.shutdownNow(); }
    }
}
