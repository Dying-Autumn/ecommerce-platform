package com.ecommerce.common.mq;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * 统一 RabbitMQ 消息信封，提供幂等事件 ID、契约版本与链路追踪键。
 */
public record MessageEnvelope<T>(
        String eventId,
        String eventType,
        int schemaVersion,
        Instant occurredAt,
        String producer,
        String traceId,
        T payload
) {
    public MessageEnvelope {
        if (eventId == null || eventId.isBlank()) {
            throw new IllegalArgumentException("eventId must not be blank");
        }
        if (eventType == null || eventType.isBlank()) {
            throw new IllegalArgumentException("eventType must not be blank");
        }
        if (schemaVersion <= 0) {
            throw new IllegalArgumentException("schemaVersion must be positive");
        }
        Objects.requireNonNull(occurredAt, "occurredAt must not be null");
        if (producer == null || producer.isBlank()) {
            throw new IllegalArgumentException("producer must not be blank");
        }
        Objects.requireNonNull(payload, "payload must not be null");
    }

    public static <T> MessageEnvelope<T> of(String eventType, String producer, String traceId, T payload) {
        return new MessageEnvelope<>(
                UUID.randomUUID().toString(),
                eventType,
                MqConstants.SCHEMA_VERSION,
                Instant.now(),
                producer,
                traceId,
                payload
        );
    }
}
