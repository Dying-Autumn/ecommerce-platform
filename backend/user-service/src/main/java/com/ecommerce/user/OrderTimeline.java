package com.ecommerce.user;

import com.ecommerce.common.status.OrderStatus;
import java.time.LocalDateTime;
import java.util.List;

/** 分工 3 可提供此只读接口。事件必须来自指定顾客的订单。 */
public interface OrderTimeline {
    record Event(LocalDateTime at, OrderStatus status) {}
    List<Event> events(long userId, String orderNo);
}
