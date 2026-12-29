package com.ecommerce.common.mq;

import com.ecommerce.common.status.OrderStatus;
import java.util.Objects;

/**
 * 订单状态变更事件载荷。
 */
public record OrderStatusChangedMessage(
        String orderNo,
        OrderStatus fromStatus,
        OrderStatus toStatus,
        String operator,
        String reason,
        String trackingNo
) {
    public OrderStatusChangedMessage {
        if (orderNo == null || orderNo.isBlank()) {
            throw new IllegalArgumentException("orderNo must not be blank");
        }
        Objects.requireNonNull(fromStatus, "fromStatus must not be null");
        Objects.requireNonNull(toStatus, "toStatus must not be null");
        fromStatus.assertCanTransitionTo(toStatus);
        if (operator == null || operator.isBlank()) {
            throw new IllegalArgumentException("operator must not be blank");
        }
    }
}
