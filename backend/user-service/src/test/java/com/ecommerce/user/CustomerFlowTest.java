package com.ecommerce.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.fasterxml.jackson.databind.*;
import com.ecommerce.common.auth.UserRole;
import com.ecommerce.common.status.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.*;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(classes=CustomerFlowTest.Config.class,properties={
    "spring.datasource.url=jdbc:h2:mem:customer;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "customer.mail.from=shop@example.test", "spring.flyway.enabled=false"})
@AutoConfigureMockMvc
class CustomerFlowTest {
    @Configuration
    @EnableAutoConfiguration
    @Import({CustomerAccounts.class,CustomerProofs.class,CartController.class,GoodsCatalog.class,
             OrderHistory.class,CustomerErrors.class,AddressBook.class,CustomerSecurity.class})
    static class Config {
        @Bean TestClock clock() { return new TestClock(); }
        @Bean OrderReceipt receipt(JdbcTemplate db) {
            return (uid,no)->db.update("update t_order set status=? where user_id=? and order_no=? and status=?",
                OrderStatus.COMPLETED.name(),uid,no,OrderStatus.DELIVERED.name())==1;
        }
        @Bean Inbox inbox() { return new Inbox(); }
        @Bean OrderTimeline timeline() {
            return (uid,no) -> {
                if (!no.equals("O4") || uid!=1L) return List.of();
                var start=java.time.LocalDateTime.of(2025,1,1,10,0);
                return List.of(new OrderTimeline.Event(start.plusMinutes(2), OrderStatus.PAID),
                    new OrderTimeline.Event(start, OrderStatus.CREATED));
            };
        }
    }
    static class TestClock extends java.time.Clock {
        long time=System.currentTimeMillis();
        public java.time.Instant instant() { return java.time.Instant.ofEpochMilli(time); }
        public java.time.ZoneId getZone() { return java.time.ZoneOffset.UTC; }
        public java.time.Clock withZone(java.time.ZoneId zone) { return java.time.Clock.fixed(instant(),zone); }
    }
    @Autowired TestClock clock;
    static class Inbox implements MailSender {
        String code;
        @Override public void send(SimpleMailMessage... messages) {
            code=messages[0].getText().split(" ")[1];
        }
    }
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired Inbox mail;
    MockHttpSession session;
    String name,email;

    void prepareSchema() throws Exception {
        try (var connection=db.getDataSource().getConnection()) {
            assertThat(connection.getMetaData().getURL()).isEqualTo("jdbc:h2:mem:customer");
        }
        db.execute("drop all objects");
        String schema=Files.readString(Path.of("../app/src/main/resources/db/migration/V1__init_schema.sql"))
            .replaceAll(" ENGINE=.*?;",";").replaceAll(" COMMENT '[^']*'","");
        String cart=new ClassPathResource("customer/V2__add_cart_and_address.sql")
            .getContentAsString(java.nio.charset.StandardCharsets.UTF_8).replaceAll(" ENGINE=.*?;",";");
        for(String sql:(schema+cart).split(";")) if(!sql.isBlank()) db.execute(sql);
    }

    @BeforeEach void init() throws Exception {
        prepareSchema();
        session=new MockHttpSession();
        name="u"+UUID.randomUUID().toString().substring(0,8);
        email=name+"@example.test";
        db.update("insert into t_inventory_sku(sku,product_name,category,unit_price,available_stock) values"
            +"('A','Book A','book',19.90,8),('B','Book B','book',19.90,0),('C','Cup','home',0.10,10)");
    }

    JsonNode call(MockHttpServletRequestBuilder req,Object body,int status) throws Exception {
        var result=mvc.perform(req.session(session).header("X-Customer-Request","1")
            .contentType("application/json").content(json.writeValueAsBytes(body)))
            .andExpect(status().is(status)).andReturn().getResponse();
        return json.readTree(result.getContentAsByteArray()).path("data");
    }
    void register() throws Exception {
        call(post("/api/auth/email-code"),Map.of("email",email),200);
        var input=Map.of("email",email,"code",mail.code,"username",name,"password","abc12345","phone","13800000000");
        call(post("/api/auth/register"),input,200);
        call(post("/api/auth/register"),input,400);
        assertThat(db.queryForObject("select password_hash from t_user",String.class)).startsWith("$2");
        login("abc12345",200);
    }
    Map<String,String> challenge(Map<String,String> body) throws Exception {
        var image=call(get("/api/auth/captcha"),null,200);
        var challenge=(CustomerSecurity.Challenge)session.getAttribute(CustomerSecurity.KEY);
        assertThat(image.has("answer")).isFalse();
        assertThat(image.path("src").asText()).startsWith("data:image/png;base64,");
        var result=new HashMap<>(body);
        result.put("captchaId",image.get("id").asText());
        result.put("captcha",challenge.answer());
        return result;
    }
    void login(String password,int expected) throws Exception {
        call(post("/api/auth/login"),challenge(Map.of("username",email,"password",password)),expected);
    }

    @Test void accountChangeAndOneTimeReset() throws Exception {
        register();
        var saved=call(patch("/api/me"),Map.of("fullName","顾客甲","email",email,"phone","13800000000","address","上海"),200);
        assertThat(saved.get("address").asText()).isEqualTo("上海");
        assertThat(saved.has("hash")).isFalse();
        call(put("/api/me/password"),Map.of("oldPassword","bad","newPassword","new12345"),400);
        call(put("/api/me/password"),Map.of("oldPassword","abc12345","newPassword","new12345"),200);
        call(get("/api/me"),null,401);
        login("new12345",200);
        call(post("/api/auth/forgot-password"),challenge(Map.of("email",email)),200);
        var reset=Map.of("token",mail.code,"newPassword","reset12345");
        call(post("/api/auth/reset-password"),reset,200);
        call(post("/api/auth/reset-password"),reset,400);
        call(get("/api/me"),null,401);
        login("new12345",400);
        login("reset12345",200);
        call(post("/api/auth/logout"),null,200);
        call(get("/api/me"),null,401);
    }

    @Test void publicSearchAndOptionalShelfFields() throws Exception {
        var page=call(get("/api/goods?category=book&minPrice=19.90&maxPrice=19.90&size=1&sort=priceAsc"),null,200);
        assertThat(page.at("/items/0/sku").asText()).isEqualTo("A");
        assertThat(page.get("hasMore").asBoolean()).isTrue();
        call(get("/api/goods?sort=new"),null,400);
        call(get("/api/goods?minPrice=25&maxPrice=20"),null,400);
        db.execute("alter table t_inventory_sku add shelf_status varchar(20)");
        db.execute("alter table t_inventory_sku add listed_at timestamp");
        db.update("update t_inventory_sku set shelf_status=?",ProductShelfStatus.ON_SHELF.name());
        db.update("update t_inventory_sku set shelf_status=?, listed_at=current_timestamp where sku='A'",
            ProductShelfStatus.OFF_SHELF.name());
        db.update("update t_inventory_sku set shelf_status=? where sku='C'",ProductShelfStatus.DRAFT.name());
        var result=call(get("/api/goods?sort=new&keyword=Book"),null,200);
        assertThat(result.at("/items/0/shelfStatus").asText()).isEqualTo(ProductShelfStatus.OFF_SHELF.name());
        assertThat(result.at("/items/0/onShelf").booleanValue()).isFalse();
        assertThat(result.at("/items/1/onShelf").booleanValue()).isTrue();
        assertThat(result.at("/items/1/available").booleanValue()).isFalse();
        assertThat(call(get("/api/goods"),null,200).get("items")).hasSize(2);
        var cart=call(post("/api/cart/preview"),List.of(Map.of("sku","A","quantity",1)),200);
        assertThat(cart.path("total").asDouble()).isZero();
    }

    @Test void duplicateDeliveryFromTwoRequestsChangesCartOnce() throws Exception {
        register();
        var body=Map.of("mergeId",UUID.randomUUID(),"items",List.of(Map.of("sku","A","quantity",2)));
        var gate=new CyclicBarrier(2);
        var pool=Executors.newFixedThreadPool(2);
        try {
            Callable<JsonNode> submit=()->{
                gate.await(5,TimeUnit.SECONDS);
                return call(post("/api/cart/merge"),body,200);
            };
            var first=pool.submit(submit);
            var second=pool.submit(submit);
            assertThat(first.get(10,TimeUnit.SECONDS).get("version").asInt()).isOne();
            assertThat(second.get(10,TimeUnit.SECONDS).get("version").asInt()).isOne();
            assertThat(db.queryForObject("select quantity from t_cart_item",Integer.class)).isEqualTo(2);
            assertThat(db.queryForObject("select count(*) from t_cart_merge",Integer.class)).isOne();
        } finally {
            pool.shutdownNow();
        }
    }

    @Test void rejectWrongEmailCodeAndStaleTab() throws Exception {
        call(post("/api/auth/email-code"),Map.of("email",email),200);
        call(post("/api/auth/register"),Map.of("email",email,"code","invalid","username",name,
            "password","abc12345","phone","13800000000"),400);
        assertThat(db.queryForObject("select count(*) from t_user",Integer.class)).isZero();
        email="new"+email;
        register();
        call(get("/api/cart").header("X-Customer-Id","999"),null,401);
        call(patch("/api/me"),Map.of("fullName","Test","email","fake@example.test",
            "phone","13800000000","code","invalid"),400);
        assertThat(call(get("/api/me"),null,200).get("email").asText()).isEqualTo(email);
    }

    @Test void rejectUnauthenticatedOrRevokedCustomerAccess() throws Exception {
        call(get("/api/me"),null,401);
        call(patch("/api/me"),Map.of(),401);
        call(put("/api/me/password"),Map.of(),401);
        call(get("/api/me/orders"),null,401);
        call(post("/api/cart/merge"),Map.of(),401);
        register();
        call(patch("/api/me").header("X-Customer-Id","999"),Map.of(),401);
        call(put("/api/me/password").header("X-Customer-Id","999"),Map.of(),401);
        db.update("update t_user set role=? where username=?",UserRole.STORE_ADMIN.name(),name);
        call(get("/api/me"),null,401);
        call(get("/api/cart"),null,401);
        login("abc12345",400);
    }

    @Test void separateCartAndProfileDataForTwoCustomers() throws Exception {
        register();
        var first=session;
        var batch=Map.of("mergeId",UUID.randomUUID(),"items",List.of(Map.of("sku","A","quantity",2)));
        call(post("/api/cart/merge"),batch,200);
        session=new MockHttpSession();
        name="b"+name;
        email=name+"@example.test";
        call(post("/api/auth/email-code"),Map.of("email",email),200);
        call(post("/api/auth/register"),Map.of("email",email,"code",mail.code,"username",name,
            "password","abc12345","phone","13800000000"),200);
        login("abc12345",200);
        assertThat(call(get("/api/cart"),null,200).get("items")).isEmpty();
        call(post("/api/cart/merge"),batch,200);
        call(delete("/api/cart/items?version=1"),null,200);
        call(patch("/api/me"),Map.of("userId",1,"fullName","第二位顾客","email",email,
            "phone","13900000000","address","测试地址"),200);
        session=first;
        assertThat(call(get("/api/me"),null,200).get("address").isNull()).isTrue();
        assertThat(call(get("/api/cart"),null,200).at("/items/0/quantity").asInt()).isEqualTo(2);
    }

    @Test void guestAndAccountCart() throws Exception {
        var lines=List.of(Map.of("sku","A","quantity",3),Map.of("sku","C","quantity",2));
        assertThat(call(post("/api/cart/preview"),lines,200).get("total").asText()).isEqualTo("59.9");
        call(get("/api/cart"),null,401);
        call(post("/api/cart/preview"),List.of(Map.of("sku","A","quantity",1.2)),400);
        var guest=call(post("/api/cart/preview?changedSku=A"),List.of(Map.of("sku","A","quantity",10)),200);
        assertThat(guest.at("/items/0/quantity").asInt()).isEqualTo(8);
        assertThat(guest.path("total").decimalValue()).isEqualByComparingTo("159.20");
        call(post("/api/cart/preview?changedSku=B"),List.of(Map.of("sku","B","quantity",1)),400);
        register();
        call(post("/api/cart/items"),Map.of("sku","B","quantity",1,"version",0),400);
        call(post("/api/cart/items"),Map.of("sku","A","quantity",2,"version",0),200);
        var batch=Map.of("mergeId",UUID.randomUUID(),"items",lines);
        for(int i=0;i<2;i++) {
            var merged=call(post("/api/cart/merge"),batch,200);
            assertThat(merged.at("/items/0/quantity").asInt()).isEqualTo(5);
            assertThat(merged.get("version").asLong()).isEqualTo(2);
        }
        call(post("/api/cart/merge"),Map.of("mergeId",batch.get("mergeId"),"items",List.of(lines.get(0))),409);
        var capped=call(post("/api/cart/items"),Map.of("sku","A","quantity",11,"version",2),200);
        assertThat(capped.at("/items/0/quantity").asInt()).isEqualTo(8);
        call(delete("/api/cart/items?version=2"),null,409);
        call(delete("/api/cart/items/A?version=3"),null,200);
        assertThat(call(delete("/api/cart/items?version=4"),null,200).get("items")).isEmpty();
    }

    @Test void ownedOrderDetailsOnly() throws Exception {
        register();
        db.update("insert into t_user(username,email,password_hash) values('other','other@example.test','x')");
        for(int i=1;i<=2;i++) db.update("insert into t_order(order_no,user_id,total_amount,status,shipping_address,idempotency_key) "
            +"values(?,?,19.90,?,'address',?)","O"+i,i,OrderStatus.PAID.name(),"k"+i);
        db.update("insert into t_order_item(order_no,sku,product_name,unit_price,quantity,subtotal) values('O1','A','Book',19.90,1,19.90)");
        db.update("insert into t_order(order_no,user_id,total_amount,status,shipping_address,idempotency_key,created_at) "
            +"values('O3',1,2.5,?,'address','k3','2020-01-01 00:00:00')",OrderStatus.PAYMENT_PENDING.name());
        db.update("insert into t_payment_record(payment_no,order_no,amount,card_masked,payment_status) "
            +"values('pay1','O1',19.90,'**** 1234',?)",PaymentStatus.SUCCESS.name());
        var own=call(get("/api/me/orders"),null,200);
        assertThat(own).hasSize(2);
        assertThat(own.at("/0/orderNo").asText()).isEqualTo("O1");
        assertThat(own.at("/1/label").asText()).isEqualTo(OrderStatus.PAYMENT_PENDING.label());
        var detail=call(get("/api/me/orders/O1"),null,200);
        assertThat(detail.get("card").asText()).isEqualTo("**** 1234");
        assertThat(detail.get("partial").asBoolean()).isTrue();
        assertThat(detail.get("events")).hasSize(2);
        assertThat(detail.at("/items/0/name").asText()).isEqualTo("Book");
        call(get("/api/me/orders/O2"),null,404);
        assertThat(call(get("/api/goods?sort=sales"),null,200).at("/items/0/sales").asInt()).isOne();
    }

    @Test void orderTimelineUsesPublicStatusesAndChronologicalOrder() throws Exception {
        register();
        assertThat(call(get("/api/me/orders"),null,200)).isEmpty();
        db.update("insert into t_order(order_no,user_id,total_amount,status,shipping_address,idempotency_key) "
            +"values('O4',1,19.90,?,'address','k4')",OrderStatus.PAID.name());
        var detail=call(get("/api/me/orders/O4"),null,200);
        assertThat(detail.get("partial").asBoolean()).isFalse();
        assertThat(detail.at("/events/0/label").asText()).isEqualTo(OrderStatus.CREATED.label());
        assertThat(detail.at("/events/1/label").asText()).isEqualTo(OrderStatus.PAID.label());
        for (var state : OrderStatus.values()) {
            db.update("update t_order set status=? where order_no='O4'",state.name());
            assertThat(call(get("/api/me/orders"),null,200).at("/0/label").asText()).isEqualTo(state.label());
        }
    }

    @Test void singleUseCaptchaLockoutAndIdleTimeout() throws Exception {
        register();
        call(post("/api/auth/logout"),null,200);
        String path="/api/auth/login";
        var input=Map.of("username",name,"password","abc12345");
        call(post(path),input,400);
        call(post("/api/auth/forgot-password"),Map.of("email",email),400);
        var bad=challenge(input);
        String correct=bad.put("captcha","wrong");
        call(post(path),bad,400);
        bad.put("captcha",correct);
        call(post(path),bad,400);
        var expired=challenge(input);
        clock.time+=120_001;
        call(post(path),expired,400);
        for(int i=0;i<4;i++) login("bad",400);
        login("abc12345",200);
        for(int i=0;i<4;i++) login("bad",400);
        call(post(path),challenge(Map.of("username",name,"password","bad")),423);
        clock.time+=899_999;
        login("abc12345",423);
        clock.time++;
        login("abc12345",200);
        clock.time+=1_799_999;
        call(get("/api/me"),null,200);
        clock.time+=1_799_999;
        assertThat(call(get("/api/auth/remaining").header("X-Customer-Id","1"),null,200).asLong()).isEqualTo(1);
        clock.time++;
        call(get("/api/me"),null,401);
    }

    @Test void addressOwnershipRangeAndDefault() throws Exception {
        register();
        String path="/api/me/addresses";
        var body=new HashMap<String,Object>(Map.of("region","海外","phone","13800000000","recipient","张三","detail","浦东新区测试路1号"));
        call(post(path),body,400);
        body.put("region","上海市");
        var first=call(post(path),body,200).at("/items/0");
        assertThat(first.get("primary").asBoolean()).isTrue();
        body.put("recipient","李四");
        body.put("primary",true);
        var items=call(post(path),body,200).path("items");
        assertThat(items.size()).isEqualTo(2);
        assertThat(items.at("/0/recipient").asText()).isEqualTo("李四");
        assertThat(items.at("/1/primary").asBoolean()).isFalse();
        var one=path+"/"+first.path("id").asLong();
        call(put(one+"/default"),null,200);
        body.put("recipient","王五");
        call(put(one),body,200);
        assertThat(call(get("/api/me"),null,200).path("address").asText()).contains("王五");
        db.update("insert into t_user(username,email,password_hash,role) values('another','b@example.test','x',?)",UserRole.CUSTOMER.name());
        db.update("insert into t_user_address(user_id,recipient,phone,region,detail,postcode) values(2,'他人','13900000000','上海市','不同地址','')");
        call(put(path+"/3"),body,400);
        call(delete(path+"/3"),null,400);
        call(put(path+"/3/default"),null,400);
        assertThat(call(delete(one),null,200).at("/items/0/primary").asBoolean()).isTrue();
        assertThat(call(get("/api/me"),null,200).path("address").asText()).contains("李四");
        call(delete(path+"/2"),null,200);
        assertThat(call(get("/api/me"),null,200).path("address").asText()).isEmpty();
    }

    @Test void filtersReceiptReviewDetailAndRepurchase() throws Exception {
        register();
        String path="/api/me/orders";
        db.update("insert into t_user(username,email,password_hash,role) values('another','b@example.test','x',?)",UserRole.CUSTOMER.name());
        for(int i=1;i<=2;i++) {
            db.update("insert into t_order(order_no,user_id,total_amount,status,shipping_address,idempotency_key,created_at) "
                +"values(?,?,19.90,?,'address',?,'2025-02-03 23:59:59')","O"+i,i,OrderStatus.DELIVERED.name(),"k"+i);
            db.update("insert into t_order_item(order_no,sku,product_name,unit_price,quantity,subtotal) values(?,'A','book',19.90,1,19.90)","O"+i);
        }
        String filter="?from=2025-02-03&to=2025-02-03&status="+OrderStatus.DELIVERED.name();
        assertThat(call(get(path+filter),null,200).at("/0/confirmable").asBoolean()).isTrue();
        assertThat(call(get(path+"/statuses"),null,200).size()).isEqualTo(OrderStatus.values().length);
        call(get(path+"?from=2025-02-04&to=2025-02-03"),null,400);
        assertThat(call(get(path+"?to=2025-02-02"),null,200)).isEmpty();
        var review=Map.of("itemId",1,"rating",5,"content","好书");
        var batch=Map.of("mergeId",UUID.randomUUID());
        String buy="/api/cart/repurchase/O1",reviews=path+"/O1/reviews";
        call(post(buy),batch,400);
        call(post(reviews),review,400);
        call(post(path+"/O2/confirm"),null,404);
        call(post(path+"/O1/confirm"),null,200);
        call(post(path+"/O1/confirm"),null,400);
        assertThat(call(get(path+filter),null,200)).isEmpty();
        db.update("update t_order set status=? where user_id=2",OrderStatus.COMPLETED.name());
        call(post("/api/cart/repurchase/O2"),batch,400);
        call(post(path+"/O2/reviews"),Map.of("itemId",2,"rating",5,"content","好书"),400);
        call(post(reviews),Map.of("itemId",2,"rating",5,"content","错单"),400);
        call(post(reviews),Map.of("itemId",1,"rating",6,"content","错分"),400);
        call(post(reviews),review,200);
        call(post(reviews),review,409);
        assertThat(call(get(path+"/O1"),null,200).at("/items/0/reviewed").asBoolean()).isTrue();
        assertThat(call(get("/api/goods/A"),null,200).get("supplier").isNull()).isTrue();
        for(String col:List.of("image_url","specification","description","supplier_name"))
            db.execute("alter table t_inventory_sku add "+col+" varchar(100)");
        db.update("update t_inventory_sku set image_url='/book.png',specification='精装',description='图书',supplier_name='书店' where sku='A'");
        var detail=call(get("/api/goods/A"),null,200);
        assertThat(detail.path("image").asText()).isEqualTo("/book.png");
        assertThat(detail.path("specification").asText()).isEqualTo("精装");
        assertThat(detail.path("supplier").asText()).isEqualTo("书店");
        assertThat(detail.at("/reviews/0/content").asText()).isEqualTo("好书");
        assertThat(detail.at("/reviews/0").has("userId")).isFalse();
        db.update("update t_inventory_sku set unit_price=20 where sku='A'");
        call(post(buy),batch,200);
        var cart=call(post(buy),batch,200);
        assertThat(cart.at("/items/0/quantity").asInt()).isEqualTo(1);
        assertThat(cart.path("total").asDouble()).isEqualTo(20);
    }
}
