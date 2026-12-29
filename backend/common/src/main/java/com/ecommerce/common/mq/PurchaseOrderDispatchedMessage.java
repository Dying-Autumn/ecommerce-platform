package com.ecommerce.common.mq;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 商店拆单后发送给供应商的采购单消息载荷。
 */
public record PurchaseOrderDispatchedMessage(
        String purchaseOrderNo,
        String orderNo,
        long supplierId,
        String customerName,
        String shippingAddress,
        Instant expectedArrivalAt,
        List<OrderLineItem> items
) {
    public PurchaseOrderDispatchedMessage {
        if (purchaseOrderNo == null || purchaseOrderNo.isBlank()) {
            throw new IllegalArgumentException("purchaseOrderNo must not be blank");
        }
        if (orderNo == null || orderNo.isBlank()) {
            throw new IllegalArgumentException("orderNo must not be blank");
        }
        if (supplierId <= 0) {
            throw new IllegalArgumentException("supplierId must be positive");
        }
        if (customerName == null || customerName.isBlank()) {
            throw new IllegalArgumentException("customerName must not be blank");
        }
        if (shippingAddress == null || shippingAddress.isBlank()) {
            throw new IllegalArgumentException("shippingAddress must not be blank");
        }
        items = List.copyOf(Objects.requireNonNull(items, "items must not be null"));
        if (items.isEmpty()) {
            throw new IllegalArgumentException("items must not be empty");
        }
    }
}
