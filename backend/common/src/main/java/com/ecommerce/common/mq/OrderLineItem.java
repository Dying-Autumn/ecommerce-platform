package com.ecommerce.common.mq;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * 消息体共用的订单/采购单商品明细快照。
 */
public record OrderLineItem(
        String sku,
        String productName,
        BigDecimal unitPrice,
        int quantity
) {
    public OrderLineItem {
        if (sku == null || sku.isBlank()) {
            throw new IllegalArgumentException("sku must not be blank");
        }
        if (productName == null || productName.isBlank()) {
            throw new IllegalArgumentException("productName must not be blank");
        }
        Objects.requireNonNull(unitPrice, "unitPrice must not be null");
        if (unitPrice.signum() < 0) {
            throw new IllegalArgumentException("unitPrice must not be negative");
        }
        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be positive");
        }
    }
}
