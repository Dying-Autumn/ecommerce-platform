package com.ecommerce.common.status;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * 订单主状态枚举与合法状态机流转规则。
 */
public enum OrderStatus {
    CREATED("待支付"),
    PAYMENT_FAILED("支付失败"),
    PAYMENT_PENDING("支付结果待确认"),
    PAID("已支付"),
    CANCELLED("已取消"),
    STORE_ACCEPTED("商店已接单"),
    STORE_REJECTED("商店已拒绝"),
    REFUNDED("已退款"),
    SENT_TO_SUPPLIER("已发供应商"),
    SUPPLIER_ACCEPTED("供应商已接单"),
    DELIVERED("已发货"),
    COMPLETED("已完成");

    private static final Map<OrderStatus, Set<OrderStatus>> TRANSITIONS;

    static {
        Map<OrderStatus, Set<OrderStatus>> map = new EnumMap<>(OrderStatus.class);
        map.put(CREATED, EnumSet.of(PAID, PAYMENT_FAILED, PAYMENT_PENDING, CANCELLED));
        map.put(PAYMENT_FAILED, EnumSet.of(PAID, PAYMENT_PENDING, CANCELLED));
        map.put(PAYMENT_PENDING, EnumSet.of(PAID, PAYMENT_FAILED, CANCELLED));
        map.put(PAID, EnumSet.of(STORE_ACCEPTED, STORE_REJECTED));
        map.put(STORE_ACCEPTED, EnumSet.of(SENT_TO_SUPPLIER));
        map.put(STORE_REJECTED, EnumSet.of(REFUNDED));
        // 若供应商拒单，允许退回商店已接单态以便改派其他供应商
        map.put(SENT_TO_SUPPLIER, EnumSet.of(SUPPLIER_ACCEPTED, STORE_ACCEPTED));
        map.put(SUPPLIER_ACCEPTED, EnumSet.of(DELIVERED));
        map.put(DELIVERED, EnumSet.of(COMPLETED));
        map.put(CANCELLED, EnumSet.noneOf(OrderStatus.class));
        map.put(REFUNDED, EnumSet.noneOf(OrderStatus.class));
        map.put(COMPLETED, EnumSet.noneOf(OrderStatus.class));
        TRANSITIONS = Collections.unmodifiableMap(map);
    }

    private final String label;

    OrderStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public Set<OrderStatus> allowedNext() {
        return Collections.unmodifiableSet(TRANSITIONS.get(this));
    }

    public boolean isTerminal() {
        return TRANSITIONS.get(this).isEmpty();
    }

    public boolean canTransitionTo(OrderStatus target) {
        return target != null && TRANSITIONS.get(this).contains(target);
    }

    public void assertCanTransitionTo(OrderStatus target) {
        if (!canTransitionTo(target)) {
            throw new IllegalStateException(
                    "Invalid order status transition: " + this + " -> " + target
            );
        }
    }
}
