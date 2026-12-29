package com.ecommerce.common.status;

/**
 * 支付流水状态枚举。
 */
public enum PaymentStatus {
    UNPAID("未支付"),
    PENDING("支付结果待确认"),
    SUCCESS("支付成功"),
    FAILED("支付失败"),
    REFUNDED("已退款");

    private final String label;

    PaymentStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
