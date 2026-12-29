package com.ecommerce.common.mq;

/**
 * RabbitMQ 交换机、队列、路由键与消息契约版本常量。
 * 生产端与消费端统一引用本类，避免硬编码字符串不一致。
 */
public final class MqConstants {

    public static final int SCHEMA_VERSION = 1;
    public static final int EMAIL_DEFAULT_MAX_RETRY = 3;

    // 交换机
    public static final String EVENTS_EXCHANGE = "ecommerce.events.topic";
    public static final String DLX_EXCHANGE = "ecommerce.dlx.topic";

    // 路由键
    public static final String RK_ORDER_CREATED = "order.created";
    public static final String RK_ORDER_STATUS_PREFIX = "order.status.";
    public static final String RK_ORDER_STATUS_PATTERN = "order.status.*";
    public static final String RK_PURCHASE_DISPATCHED = "purchase.dispatched";
    public static final String RK_EMAIL_NOTIFICATION = "email.notify";
    public static final String RK_INVENTORY_CHANGED = "inventory.changed";
    public static final String RK_DEAD_LETTER = "dlq.failed";
    public static final String RK_DEAD_LETTER_PATTERN = "dlq.#";

    // 队列名
    public static final String QUEUE_ORDER_CREATED = "ecommerce.store.order-created.q";
    public static final String QUEUE_ORDER_STATUS_CHANGED = "ecommerce.order.status-changed.q";
    public static final String QUEUE_PURCHASE_DISPATCHED = "ecommerce.supplier.purchase-dispatched.q";
    public static final String QUEUE_EMAIL_NOTIFICATION = "ecommerce.store.email-notification.q";
    public static final String QUEUE_INVENTORY_CHANGED = "ecommerce.inventory.changed.q";
    public static final String QUEUE_DEAD_LETTER = "ecommerce.dead-letter.q";

    private MqConstants() {
    }
}
