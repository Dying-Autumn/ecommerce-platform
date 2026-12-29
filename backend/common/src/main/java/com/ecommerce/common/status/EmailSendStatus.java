package com.ecommerce.common.status;

/**
 * 客户 E-mail 通知发送状态枚举。
 */
public enum EmailSendStatus {
    PENDING("待发送"),
    SENT("已发送"),
    RETRY("待重试"),
    FAILED("发送失败");

    private final String label;

    EmailSendStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
