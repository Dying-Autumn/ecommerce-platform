-- 分工 2 模块草案，供合入共享 Flyway V2。此目录不会自动执行。
CREATE TABLE t_cart (
    user_id BIGINT PRIMARY KEY,
    version BIGINT NOT NULL DEFAULT 0,
    FOREIGN KEY (user_id) REFERENCES t_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE t_cart_item (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    sku VARCHAR(32) NOT NULL,
    quantity INT NOT NULL CHECK (quantity > 0),
    UNIQUE (user_id, sku),
    FOREIGN KEY (user_id) REFERENCES t_cart(user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE t_cart_merge (
    user_id BIGINT NOT NULL,
    merge_id CHAR(36) NOT NULL,
    payload_hash CHAR(64) NOT NULL,
    result_json TEXT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, merge_id),
    FOREIGN KEY (user_id) REFERENCES t_cart(user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE t_user_address (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    recipient VARCHAR(40) NOT NULL,
    phone VARCHAR(11) NOT NULL,
    region VARCHAR(32) NOT NULL,
    detail VARCHAR(160) NOT NULL,
    postcode VARCHAR(6) NOT NULL,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    FOREIGN KEY (user_id) REFERENCES t_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE t_product_review (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    order_item_id BIGINT NOT NULL UNIQUE,
    sku VARCHAR(32) NOT NULL,
    rating INT NOT NULL CHECK (rating BETWEEN 1 AND 5),
    content VARCHAR(1000) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX ix_review_sku (sku, id),
    FOREIGN KEY (user_id) REFERENCES t_user(id),
    FOREIGN KEY (order_item_id) REFERENCES t_order_item(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
