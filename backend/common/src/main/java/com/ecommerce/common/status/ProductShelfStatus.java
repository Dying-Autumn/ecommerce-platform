package com.ecommerce.common.status;

/**
 * 商品上架状态枚举。
 */
public enum ProductShelfStatus {
    DRAFT("待上架"),
    ON_SHELF("已上架"),
    OFF_SHELF("已下架");

    private final String label;

    ProductShelfStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
