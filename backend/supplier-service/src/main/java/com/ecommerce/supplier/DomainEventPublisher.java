package com.ecommerce.supplier;

import com.ecommerce.common.mq.MessageEnvelope;

/**
 * 领域事件发布口：供应商模块只负责“产出消息”，投递通道由分工 1 的 RabbitMQ 基础设施承接。
 *
 * TODO 分工 1 的 spring-boot-starter-amqp 与交换机/队列声明就绪后，
 * 用基于 RabbitTemplate 的实现替换 LoggingEventPublisher，并按 MqConstants 路由键投递。
 */
public interface DomainEventPublisher {
    void publish(MessageEnvelope<?> envelope);
}
