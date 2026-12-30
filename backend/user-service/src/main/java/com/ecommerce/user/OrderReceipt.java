package com.ecommerce.user;

/**
 * 由订单模块提供。须在提交时再次校验归属与 DELIVERED 状态，
 * 原子流转至 COMPLETED 并记录事件。状态已变化时返回 false。
 */
@FunctionalInterface
public interface OrderReceipt {
    boolean confirm(long userId,String orderNo);
}
