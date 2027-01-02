-- Enhance t_inventory_sku with display & shelf lifecycle columns expected by GoodsCatalog
ALTER TABLE t_inventory_sku
    ADD COLUMN shelf_status VARCHAR(24) NOT NULL DEFAULT 'ON_SHELF' COMMENT '上架状态：DRAFT / ON_SHELF / OFF_SHELF' AFTER safety_stock,
    ADD COLUMN listed_at DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '上架时间' AFTER shelf_status,
    ADD COLUMN image_url VARCHAR(512) NULL COMMENT '商品主图 URL' AFTER listed_at,
    ADD COLUMN specification VARCHAR(255) NULL COMMENT '商品规格' AFTER image_url,
    ADD COLUMN description TEXT NULL COMMENT '商品描述' AFTER specification,
    ADD COLUMN supplier_name VARCHAR(128) NULL COMMENT '供应商名称' AFTER description;
