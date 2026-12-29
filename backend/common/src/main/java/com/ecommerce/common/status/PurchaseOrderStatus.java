package com.ecommerce.common.status;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * 商店拆单后发给供应商的采购单状态枚举与合法流转规则。
 */
public enum PurchaseOrderStatus {
    PENDING("待确认"),
    ACCEPTED("已接单"),
    PARTIAL_ACCEPTED("部分接单"),
    REJECTED("已拒单"),
    SHIPPED("已发货"),
    COMPLETED("已完成");

    private static final Map<PurchaseOrderStatus, Set<PurchaseOrderStatus>> TRANSITIONS;

    static {
        Map<PurchaseOrderStatus, Set<PurchaseOrderStatus>> map = new EnumMap<>(PurchaseOrderStatus.class);
        map.put(PENDING, EnumSet.of(ACCEPTED, PARTIAL_ACCEPTED, REJECTED));
        map.put(ACCEPTED, EnumSet.of(SHIPPED));
        map.put(PARTIAL_ACCEPTED, EnumSet.of(SHIPPED));
        map.put(SHIPPED, EnumSet.of(COMPLETED));
        map.put(REJECTED, EnumSet.noneOf(PurchaseOrderStatus.class));
        map.put(COMPLETED, EnumSet.noneOf(PurchaseOrderStatus.class));
        TRANSITIONS = Collections.unmodifiableMap(map);
    }

    private final String label;

    PurchaseOrderStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public Set<PurchaseOrderStatus> allowedNext() {
        return Collections.unmodifiableSet(TRANSITIONS.get(this));
    }

    public boolean isTerminal() {
        return TRANSITIONS.get(this).isEmpty();
    }

    public boolean canTransitionTo(PurchaseOrderStatus target) {
        return target != null && TRANSITIONS.get(this).contains(target);
    }

    public void assertCanTransitionTo(PurchaseOrderStatus target) {
        if (!canTransitionTo(target)) {
            throw new IllegalStateException(
                    "Invalid purchase order status transition: " + this + " -> " + target
            );
        }
    }
}
