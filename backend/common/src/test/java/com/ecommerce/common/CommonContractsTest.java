package com.ecommerce.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ecommerce.common.auth.AuthPrincipal;
import com.ecommerce.common.auth.Permission;
import com.ecommerce.common.auth.UserRole;
import com.ecommerce.common.mq.EmailNotificationMessage;
import com.ecommerce.common.mq.MessageEnvelope;
import com.ecommerce.common.mq.MqConstants;
import com.ecommerce.common.mq.OrderCreatedMessage;
import com.ecommerce.common.mq.OrderLineItem;
import com.ecommerce.common.mq.OrderStatusChangedMessage;
import com.ecommerce.common.redis.RedisConstants;
import com.ecommerce.common.status.OrderStatus;
import com.ecommerce.common.status.PurchaseOrderStatus;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CommonContractsTest {

    @Test
    void orderStatusTransitionsFollowStateMachine() {
        assertTrue(OrderStatus.CREATED.canTransitionTo(OrderStatus.PAID));
        assertTrue(OrderStatus.PAID.canTransitionTo(OrderStatus.STORE_ACCEPTED));
        assertTrue(OrderStatus.SENT_TO_SUPPLIER.canTransitionTo(OrderStatus.STORE_ACCEPTED));
        assertTrue(OrderStatus.DELIVERED.canTransitionTo(OrderStatus.COMPLETED));
        assertFalse(OrderStatus.CREATED.canTransitionTo(OrderStatus.DELIVERED));
        assertTrue(OrderStatus.COMPLETED.isTerminal());
        assertThrows(
                IllegalStateException.class,
                () -> OrderStatus.COMPLETED.assertCanTransitionTo(OrderStatus.PAID)
        );
    }

    @Test
    void purchaseOrderStatusTransitionsFollowRules() {
        assertTrue(PurchaseOrderStatus.PENDING.canTransitionTo(PurchaseOrderStatus.PARTIAL_ACCEPTED));
        assertTrue(PurchaseOrderStatus.PARTIAL_ACCEPTED.canTransitionTo(PurchaseOrderStatus.SHIPPED));
        assertFalse(PurchaseOrderStatus.REJECTED.canTransitionTo(PurchaseOrderStatus.SHIPPED));
        assertTrue(PurchaseOrderStatus.REJECTED.isTerminal());
    }

    @Test
    void rolesAndPermissionsAreStrictlyIsolated() {
        assertTrue(UserRole.ORDER_PROCESSOR.hasPermission(Permission.STORE_ORDER_REVIEW));
        assertFalse(UserRole.ORDER_PROCESSOR.hasPermission(Permission.STORE_GOODS_MANAGE));
        assertTrue(UserRole.SALES_ANALYST.hasPermission(Permission.STORE_SALES_STATS_EXPORT));
        assertFalse(UserRole.SALES_ANALYST.hasPermission(Permission.STORE_ORDER_REVIEW));
        assertTrue(UserRole.STORE_ADMIN.hasPermission(Permission.STORE_GOODS_MANAGE));
        assertFalse(UserRole.STORE_ADMIN.hasPermission(Permission.STORE_SALES_STATS_EXPORT));
    }

    @Test
    void authPrincipalEnforcesSupplierAndCustomerIsolation() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new AuthPrincipal(10L, "sup1", UserRole.SUPPLIER, null)
        );

        AuthPrincipal customer = new AuthPrincipal(1L, "alice", UserRole.CUSTOMER, null);
        assertTrue(customer.canAccessUserData(1L));
        assertFalse(customer.canAccessUserData(2L));
        assertFalse(customer.canAccessSupplierData(100L));

        AuthPrincipal supplier = new AuthPrincipal(2L, "supA", UserRole.SUPPLIER, 100L);
        assertTrue(supplier.canAccessSupplierData(100L));
        assertFalse(supplier.canAccessSupplierData(200L));
        assertThrows(SecurityException.class, () -> supplier.requirePermission(Permission.STORE_ORDER_REVIEW));
    }

    @Test
    void mqEnvelopeAndPayloadsAreValidatedAndImmutable() {
        List<OrderLineItem> items = new ArrayList<>();
        items.add(new OrderLineItem("SKU-001", "机械键盘", new BigDecimal("299.00"), 1));
        OrderCreatedMessage created = new OrderCreatedMessage(
                "ORD-20261229-001",
                1L,
                new BigDecimal("299.00"),
                "PAY-001",
                "**** **** **** 4242",
                items
        );
        items.clear();
        assertEquals(1, created.items().size());

        MessageEnvelope<OrderCreatedMessage> env = MessageEnvelope.of(
                MqConstants.RK_ORDER_CREATED,
                "order-service",
                created.orderNo(),
                created
        );
        assertNotNull(env.eventId());
        assertEquals(MqConstants.SCHEMA_VERSION, env.schemaVersion());

        EmailNotificationMessage email = EmailNotificationMessage.of(
                created.orderNo(),
                "alice@example.com",
                "ORDER_ACCEPTED",
                "订单已接单",
                "您的订单已通过审核"
        );
        assertEquals(MqConstants.EMAIL_DEFAULT_MAX_RETRY, email.maxRetry());

        assertThrows(
                IllegalStateException.class,
                () -> new OrderStatusChangedMessage(
                        created.orderNo(),
                        OrderStatus.CREATED,
                        OrderStatus.DELIVERED,
                        "system",
                        null,
                        null
                )
        );
    }

    @Test
    void redisKeysAndTtlsFollowNamespaceContract() {
        assertEquals("ecommerce:auth:captcha:c1", RedisConstants.captchaKey("c1"));
        assertEquals("ecommerce:auth:email-code:a@example.com", RedisConstants.emailCodeKey("a@example.com"));
        assertEquals("ecommerce:auth:password-reset:t1", RedisConstants.passwordResetKey("t1"));
        assertEquals("ecommerce:auth:login-fail:42", RedisConstants.loginFailKey(42L));
        assertEquals("ecommerce:auth:login-lock:42", RedisConstants.loginLockKey(42L));
        assertEquals("ecommerce:goods:detail:SKU-1", RedisConstants.goodsDetailKey("SKU-1"));
        assertEquals("ecommerce:mq:dedup:evt-1", RedisConstants.mqDedupKey("evt-1"));
        assertThrows(IllegalArgumentException.class, () -> RedisConstants.captchaKey(" "));
        assertThrows(IllegalArgumentException.class, () -> RedisConstants.loginFailKey(0L));
    }
}
