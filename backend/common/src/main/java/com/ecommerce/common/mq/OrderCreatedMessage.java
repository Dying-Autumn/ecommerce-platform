package com.ecommerce.common.mq;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * 支付成功后由 order-service 发出的订单消息载荷（严禁携带明文卡号或 CVV）。
 */
public record OrderCreatedMessage(
        String orderNo,
        long userId,
        BigDecimal totalAmount,
        String paymentNo,
        String cardMasked,
        List<OrderLineItem> items
) {
    public OrderCreatedMessage {
        if (orderNo == null || orderNo.isBlank()) {
            throw new IllegalArgumentException("orderNo must not be blank");
        }
        if (userId <= 0) {
            throw new IllegalArgumentException("userId must be positive");
        }
        Objects.requireNonNull(totalAmount, "totalAmount must not be null");
        if (paymentNo == null || paymentNo.isBlank()) {
            throw new IllegalArgumentException("paymentNo must not be blank");
        }
        if (cardMasked == null || cardMasked.isBlank()) {
            throw new IllegalArgumentException("cardMasked must not be blank");
        }
        items = List.copyOf(Objects.requireNonNull(items, "items must not be null"));
        if (items.isEmpty()) {
            throw new IllegalArgumentException("items must not be empty");
        }
    }
}
