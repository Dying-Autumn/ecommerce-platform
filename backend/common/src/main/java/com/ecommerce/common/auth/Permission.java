package com.ecommerce.common.auth;

/**
 * 细粒度权限点枚举。
 */
public enum Permission {
    // 公共 / 客户端
    GOODS_READ,
    CART_MANAGE,
    ORDER_CREATE,
    ORDER_PAY,
    ORDER_READ_OWN,
    ORDER_CANCEL_OWN,
    ORDER_CONFIRM_OWN,
    REVIEW_CREATE,
    PROFILE_MANAGE_OWN,

    // 货物商店 - 订单处理员
    STORE_ORDER_READ,
    STORE_ORDER_REVIEW,
    STORE_EMAIL_NOTIFY,
    STORE_PURCHASE_DISPATCH,

    // 货物商店 - 销售统计员
    STORE_SALES_STATS_READ,
    STORE_SALES_STATS_EXPORT,

    // 货物商店 - 商店管理员
    STORE_GOODS_MANAGE,
    STORE_SUPPLIER_MANAGE,

    // 供应商
    SUPPLIER_ORDER_READ_OWN,
    SUPPLIER_ORDER_ACCEPT,
    SUPPLIER_ORDER_DELIVER,
    SUPPLIER_INVENTORY_MANAGE_OWN
}
