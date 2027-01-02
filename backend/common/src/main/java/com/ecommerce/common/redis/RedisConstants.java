package com.ecommerce.common.redis;

import java.time.Duration;

/**
 * Redis 非关系型数据库键命名空间与 TTL 契约。
 * 各模块统一引用本类生成 Key，避免硬编码前缀冲突或漏设过期时间。
 */
public final class RedisConstants {

    public static final String KEY_PREFIX = "ecommerce:";

    // 认证与临时凭证命名空间
    public static final String PREFIX_CAPTCHA = KEY_PREFIX + "auth:captcha:";
    public static final String PREFIX_EMAIL_CODE = KEY_PREFIX + "auth:email-code:";
    public static final String PREFIX_EMAIL_CODE_COOLDOWN = KEY_PREFIX + "auth:email-code:cd:";
    public static final String PREFIX_EMAIL_CODE_ATTEMPTS = KEY_PREFIX + "auth:email-code:att:";
    public static final String PREFIX_PASSWORD_RESET = KEY_PREFIX + "auth:password-reset:";
    public static final String PREFIX_PASSWORD_RESET_COOLDOWN = KEY_PREFIX + "auth:password-reset:cd:";
    public static final String PREFIX_LOGIN_FAIL = KEY_PREFIX + "auth:login-fail:";
    public static final String PREFIX_LOGIN_LOCK = KEY_PREFIX + "auth:login-lock:";
    public static final String PREFIX_SESSION = KEY_PREFIX + "auth:session:";

    // 商品缓存与消息幂等去重命名空间
    public static final String PREFIX_GOODS_DETAIL = KEY_PREFIX + "goods:detail:";
    public static final String PREFIX_MQ_DEDUP = KEY_PREFIX + "mq:dedup:";

    // TTL 与安全阈值
    public static final Duration TTL_CAPTCHA = Duration.ofMinutes(2);
    public static final Duration TTL_EMAIL_CODE = Duration.ofMinutes(10);
    public static final Duration TTL_EMAIL_COOLDOWN = Duration.ofSeconds(60);
    public static final Duration TTL_PASSWORD_RESET = Duration.ofMinutes(10);
    public static final Duration TTL_LOGIN_LOCK = Duration.ofMinutes(15);
    public static final Duration TTL_SESSION = Duration.ofMinutes(30);
    public static final Duration TTL_GOODS_DETAIL = Duration.ofMinutes(5);
    public static final Duration TTL_MQ_DEDUP = Duration.ofDays(7);

    public static final int EMAIL_CODE_MAX_ATTEMPTS = 5;
    public static final int LOGIN_MAX_FAILURES = 5;

    private RedisConstants() {
    }

    private static String requirePart(String name, String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value.strip();
    }

    public static String captchaKey(String id) {
        return PREFIX_CAPTCHA + requirePart("captchaId", id);
    }

    public static String emailCodeKey(String email) {
        return PREFIX_EMAIL_CODE + requirePart("email", email);
    }

    public static String emailCodeCooldownKey(String email) {
        return PREFIX_EMAIL_CODE_COOLDOWN + requirePart("email", email);
    }

    public static String emailCodeAttemptsKey(String email) {
        return PREFIX_EMAIL_CODE_ATTEMPTS + requirePart("email", email);
    }

    public static String passwordResetKey(String token) {
        return PREFIX_PASSWORD_RESET + requirePart("token", token);
    }

    public static String passwordResetCooldownKey(String email) {
        return PREFIX_PASSWORD_RESET_COOLDOWN + requirePart("email", email);
    }

    public static String loginFailKey(long userId) {
        if (userId <= 0) {
            throw new IllegalArgumentException("userId must be positive");
        }
        return PREFIX_LOGIN_FAIL + userId;
    }

    public static String loginLockKey(long userId) {
        if (userId <= 0) {
            throw new IllegalArgumentException("userId must be positive");
        }
        return PREFIX_LOGIN_LOCK + userId;
    }

    public static String sessionKey(String sessionId) {
        return PREFIX_SESSION + requirePart("sessionId", sessionId);
    }

    public static String goodsDetailKey(String sku) {
        return PREFIX_GOODS_DETAIL + requirePart("sku", sku);
    }

    public static String mqDedupKey(String eventId) {
        return PREFIX_MQ_DEDUP + requirePart("eventId", eventId);
    }
}
