package com.ecommerce.common.auth;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * 系统角色枚举与默认权限映射（严格按最小权限原则隔离菜单与接口）。
 */
public enum UserRole {
    CUSTOMER("客户"),
    ORDER_PROCESSOR("订单处理员"),
    SALES_ANALYST("销售统计员"),
    STORE_ADMIN("商店管理员"),
    SUPPLIER("供应商");

    private static final Map<UserRole, Set<Permission>> ROLE_PERMISSIONS;

    static {
        Map<UserRole, Set<Permission>> map = new EnumMap<>(UserRole.class);
        map.put(CUSTOMER, EnumSet.of(
                Permission.GOODS_READ,
                Permission.CART_MANAGE,
                Permission.ORDER_CREATE,
                Permission.ORDER_PAY,
                Permission.ORDER_READ_OWN,
                Permission.ORDER_CANCEL_OWN,
                Permission.ORDER_CONFIRM_OWN,
                Permission.REVIEW_CREATE,
                Permission.PROFILE_MANAGE_OWN
        ));
        map.put(ORDER_PROCESSOR, EnumSet.of(
                Permission.GOODS_READ,
                Permission.STORE_ORDER_READ,
                Permission.STORE_ORDER_REVIEW,
                Permission.STORE_EMAIL_NOTIFY,
                Permission.STORE_PURCHASE_DISPATCH
        ));
        map.put(SALES_ANALYST, EnumSet.of(
                Permission.GOODS_READ,
                Permission.STORE_SALES_STATS_READ,
                Permission.STORE_SALES_STATS_EXPORT
        ));
        map.put(STORE_ADMIN, EnumSet.of(
                Permission.GOODS_READ,
                Permission.STORE_GOODS_MANAGE,
                Permission.STORE_SUPPLIER_MANAGE
        ));
        map.put(SUPPLIER, EnumSet.of(
                Permission.SUPPLIER_ORDER_READ_OWN,
                Permission.SUPPLIER_ORDER_ACCEPT,
                Permission.SUPPLIER_ORDER_DELIVER,
                Permission.SUPPLIER_INVENTORY_MANAGE_OWN
        ));
        ROLE_PERMISSIONS = Collections.unmodifiableMap(map);
    }

    private final String label;

    UserRole(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean isStoreStaff() {
        return this == ORDER_PROCESSOR || this == SALES_ANALYST || this == STORE_ADMIN;
    }

    public Set<Permission> permissions() {
        return Collections.unmodifiableSet(ROLE_PERMISSIONS.get(this));
    }

    public boolean hasPermission(Permission permission) {
        return permission != null && ROLE_PERMISSIONS.get(this).contains(permission);
    }
}
