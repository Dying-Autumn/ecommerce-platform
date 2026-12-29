package com.ecommerce.common.mq;

/**
 * 异步客户 E-mail 通知消息载荷。
 */
public record EmailNotificationMessage(
        String orderNo,
        String recipient,
        String templateCode,
        String subject,
        String body,
        int maxRetry
) {
    public EmailNotificationMessage {
        if (recipient == null || recipient.isBlank()) {
            throw new IllegalArgumentException("recipient must not be blank");
        }
        if (templateCode == null || templateCode.isBlank()) {
            throw new IllegalArgumentException("templateCode must not be blank");
        }
        if (subject == null || subject.isBlank()) {
            throw new IllegalArgumentException("subject must not be blank");
        }
        if (body == null || body.isBlank()) {
            throw new IllegalArgumentException("body must not be blank");
        }
        if (maxRetry < 0) {
            throw new IllegalArgumentException("maxRetry must not be negative");
        }
    }

    public static EmailNotificationMessage of(
            String orderNo,
            String recipient,
            String templateCode,
            String subject,
            String body
    ) {
        return new EmailNotificationMessage(
                orderNo,
                recipient,
                templateCode,
                subject,
                body,
                MqConstants.EMAIL_DEFAULT_MAX_RETRY
        );
    }
}
