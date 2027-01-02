package com.ecommerce.supplier;

import com.ecommerce.common.mq.MessageEnvelope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 默认实现：仅记录日志，待分工 1 的 AMQP 环境就绪后替换为 RabbitTemplate 投递。
 */
@Component
class LoggingEventPublisher implements DomainEventPublisher {
    private static final Logger log = LoggerFactory.getLogger(LoggingEventPublisher.class);

    @Override
    public void publish(MessageEnvelope<?> envelope) {
        log.info("[supplier] 发布事件 type={} payload={} traceId={}",
                envelope.eventType(), envelope.payload(), envelope.traceId());
    }
}
