package com.ecommerce.common.mq;

/**
 * 库存变动事件载荷（供审计流水与商品可用库存同步使用）。
 */
public record InventoryAdjustedMessage(
        String sku,
        int delta,
        int afterStock,
        String reason,
        String operator,
        String referenceNo
) {
    public InventoryAdjustedMessage {
        if (sku == null || sku.isBlank()) {
            throw new IllegalArgumentException("sku must not be blank");
        }
        if (afterStock < 0) {
            throw new IllegalArgumentException("afterStock must not be negative");
        }
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("reason must not be blank");
        }
        if (operator == null || operator.isBlank()) {
            throw new IllegalArgumentException("operator must not be blank");
        }
    }
}
