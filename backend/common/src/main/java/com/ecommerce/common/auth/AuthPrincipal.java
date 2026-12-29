package com.ecommerce.common.auth;

import java.util.Objects;

/**
 * 统一登录认证主体契约，内置功能权限与数据隔离校验方法。
 *
 * @param userId     用户主键
 * @param username   登录名
 * @param role       系统角色
 * @param supplierId 所属供应商 ID（当 role 为 SUPPLIER 时必填）
 */
public record AuthPrincipal(
        long userId,
        String username,
        UserRole role,
        Long supplierId
) {
    public AuthPrincipal {
        if (userId <= 0) {
            throw new IllegalArgumentException("userId must be positive");
        }
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("username must not be blank");
        }
        Objects.requireNonNull(role, "role must not be null");
        if (role == UserRole.SUPPLIER && (supplierId == null || supplierId <= 0)) {
            throw new IllegalArgumentException("supplierId is required for SUPPLIER role");
        }
    }

    public boolean hasPermission(Permission permission) {
        return role.hasPermission(permission);
    }

    public void requirePermission(Permission permission) {
        if (!hasPermission(permission)) {
            throw new SecurityException("Permission denied: " + permission + " for role " + role);
        }
    }

    public boolean canAccessUserData(long targetUserId) {
        if (role == UserRole.CUSTOMER) {
            return userId == targetUserId;
        }
        return role.isStoreStaff();
    }

    public boolean canAccessSupplierData(long targetSupplierId) {
        if (role == UserRole.SUPPLIER) {
            return supplierId != null && supplierId == targetSupplierId;
        }
        return role.isStoreStaff();
    }
}
