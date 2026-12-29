-- Initial single-datasource MySQL schema managed by Flyway
-- Aligned with designBlueprint.ts core domain tables

CREATE TABLE t_user (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '用户主键',
    username VARCHAR(64) NOT NULL COMMENT '登录名',
    password_hash VARCHAR(128) NOT NULL COMMENT 'BCrypt 密文，禁存明文',
    full_name VARCHAR(64) NULL COMMENT '显示名称',
    email VARCHAR(128) NOT NULL COMMENT '用于通知与找回密码',
    phone VARCHAR(32) NULL COMMENT '联系电话',
    role VARCHAR(24) NOT NULL DEFAULT 'CUSTOMER' COMMENT 'CUSTOMER / STORE / SUPPLIER',
    default_address VARCHAR(255) NULL COMMENT '默认派送地址',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_username (username),
    UNIQUE KEY uk_user_email (email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户账户与收货信息';

CREATE TABLE t_inventory_sku (
    sku VARCHAR(32) NOT NULL COMMENT '商品 SKU 编码',
    product_name VARCHAR(128) NOT NULL COMMENT '货物名称',
    category VARCHAR(64) NOT NULL DEFAULT 'DEFAULT' COMMENT '商品品类',
    unit_price DECIMAL(12, 2) NOT NULL DEFAULT 0.00 COMMENT '单价',
    available_stock INT NOT NULL DEFAULT 0 COMMENT '当前可用库存',
    safety_stock INT NOT NULL DEFAULT 10 COMMENT '低库存预警阈值',
    version INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号（防并发超卖）',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (sku),
    CONSTRAINT chk_inventory_stock_non_negative CHECK (available_stock >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商品与库存表';

CREATE TABLE t_inventory_log (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '流水主键',
    sku VARCHAR(32) NOT NULL COMMENT '关联 SKU',
    delta INT NOT NULL COMMENT '变动数量',
    after_stock INT NOT NULL COMMENT '变更后余额',
    reason VARCHAR(128) NOT NULL COMMENT '出库扣减/补货/盘点原因',
    operator VARCHAR(64) NOT NULL COMMENT '操作人或系统任务',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_inventory_log_sku (sku),
    CONSTRAINT fk_inventory_log_sku FOREIGN KEY (sku) REFERENCES t_inventory_sku (sku)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='库存变更审计流水';

CREATE TABLE t_order (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '订单主键',
    order_no VARCHAR(32) NOT NULL COMMENT '业务订单号',
    user_id BIGINT NOT NULL COMMENT '下单用户',
    total_amount DECIMAL(12, 2) NOT NULL COMMENT '订单总额',
    status VARCHAR(24) NOT NULL COMMENT '订单状态枚举',
    shipping_address VARCHAR(255) NOT NULL COMMENT '收货地址',
    tracking_no VARCHAR(64) NULL COMMENT '物流运单号',
    reject_reason VARCHAR(255) NULL COMMENT '拒绝原因',
    idempotency_key VARCHAR(64) NOT NULL COMMENT '防止重复下单',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_order_no (order_no),
    UNIQUE KEY uk_order_idempotency_key (idempotency_key),
    KEY idx_order_user_id (user_id),
    KEY idx_order_status (status),
    CONSTRAINT fk_order_user FOREIGN KEY (user_id) REFERENCES t_user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='订单主表';

CREATE TABLE t_order_item (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '明细主键',
    order_no VARCHAR(32) NOT NULL COMMENT '关联订单号',
    sku VARCHAR(32) NOT NULL COMMENT '商品 SKU',
    product_name VARCHAR(128) NOT NULL COMMENT '下单时商品名称快照',
    unit_price DECIMAL(12, 2) NOT NULL COMMENT '下单时单价快照',
    quantity INT NOT NULL COMMENT '购买数量',
    subtotal DECIMAL(12, 2) NOT NULL COMMENT '明细小计',
    PRIMARY KEY (id),
    KEY idx_order_item_order_no (order_no),
    KEY idx_order_item_sku (sku),
    CONSTRAINT fk_order_item_order FOREIGN KEY (order_no) REFERENCES t_order (order_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='订单明细表';

CREATE TABLE t_payment_record (
    payment_no VARCHAR(32) NOT NULL COMMENT '支付流水号',
    order_no VARCHAR(32) NOT NULL COMMENT '关联订单',
    amount DECIMAL(12, 2) NOT NULL COMMENT '支付金额',
    card_masked VARCHAR(24) NOT NULL COMMENT '脱敏卡号（仅后4位），禁存 CVV',
    payment_status VARCHAR(16) NOT NULL COMMENT 'SUCCESS / FAILED',
    eis_sync_flag TINYINT NOT NULL DEFAULT 0 COMMENT '是否已同步 EIS',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (payment_no),
    KEY idx_payment_order_no (order_no),
    CONSTRAINT fk_payment_order FOREIGN KEY (order_no) REFERENCES t_order (order_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='信用卡支付流水（脱敏）';

CREATE TABLE t_email_log (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '日志主键',
    order_no VARCHAR(32) NULL COMMENT '关联订单号',
    recipient VARCHAR(128) NOT NULL COMMENT '收件人邮箱',
    subject VARCHAR(255) NOT NULL COMMENT '邮件主题',
    body TEXT NOT NULL COMMENT '通知内容摘要',
    send_status VARCHAR(16) NOT NULL COMMENT 'SENT / RETRY / FAILED',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_email_log_order_no (order_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='客户 E-mail 通知留痕';
