package com.ecommerce.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 启动时探测 Redis 非关系型数据库连通性，并在不可用时快速失败。
 */
@Component
@ConditionalOnProperty(name = "app.redis.enabled", havingValue = "true")
public class RedisStartupProbe {

    private static final Logger log = LoggerFactory.getLogger(RedisStartupProbe.class);

    private final StringRedisTemplate redis;
    private final String host;
    private final int port;
    private final int database;

    public RedisStartupProbe(
            StringRedisTemplate redis,
            @Value("${spring.data.redis.host:127.0.0.1}") String host,
            @Value("${spring.data.redis.port:6379}") int port,
            @Value("${spring.data.redis.database:0}") int database
    ) {
        this.redis = redis;
        this.host = host;
        this.port = port;
        this.database = database;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void verifyConnection() {
        String pong = redis.execute((RedisConnection conn) -> conn.ping());
        if (!"PONG".equalsIgnoreCase(pong)) {
            throw new IllegalStateException("Unexpected Redis PING response: " + pong);
        }
        log.info("Redis connected: {}:{}/{} -> {}", host, port, database, pong);
    }
}
