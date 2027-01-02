package com.ecommerce.supplier;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * 库存台账：所有库存增减的唯一入口。
 *
 * 出库基于 t_inventory_sku.version 乐观锁实现并发防超卖：
 * 先读版本号，再带 version 与 available_stock>=扣减量 条件更新，冲突则重试。
 * 数据库层的 CHECK (available_stock >= 0) 是最后一道兜底。
 */
@Component
class StockLedger {
    private static final int MAX_RETRY = 3;

    private final JdbcTemplate db;

    StockLedger(JdbcTemplate db) {
        this.db = db;
    }

    /** 入库：正整数校验由调用方完成；返回变更后库存。 */
    int stockIn(String sku, int quantity, String reason, String operator) {
        int updated = db.update(
                "update t_inventory_sku set available_stock = available_stock + ?, version = version + 1 where sku = ?",
                quantity, sku);
        SupplierErrors.notFound(updated == 1, "SKU 不存在: " + sku);
        int after = current(sku);
        writeLog(sku, quantity, after, reason, operator);
        return after;
    }

    /**
     * 出库（乐观锁防超卖）：库存不足立即拒绝（400）；
     * 版本冲突重试最多 {@value MAX_RETRY} 次，仍失败返回 409。
     */
    int stockOut(String sku, int quantity, String reason, String operator) {
        Integer available = db.queryForObject(
                "select available_stock from t_inventory_sku where sku = ?", Integer.class, sku);
        SupplierErrors.notFound(available != null, "SKU 不存在: " + sku);
        if (available < quantity) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "库存不足：SKU " + sku + " 当前可用 " + available + "，需要 " + quantity);
        }
        for (int attempt = 1; attempt <= MAX_RETRY; attempt++) {
            int version = versionOf(sku);
            int updated = db.update(
                    "update t_inventory_sku set available_stock = available_stock - ?, version = version + 1 "
                            + "where sku = ? and version = ? and available_stock >= ?",
                    quantity, sku, version, quantity);
            if (updated == 1) {
                int after = current(sku);
                writeLog(sku, -quantity, after, reason, operator);
                return after;
            }
        }
        throw new ResponseStatusException(HttpStatus.CONFLICT,
                "库存并发冲突，SKU " + sku + " 请稍后重试");
    }

    /** 追加库存变更流水（t_inventory_log），所有出入库动作必须留痕。 */
    void writeLog(String sku, int delta, int afterStock, String reason, String operator) {
        db.update("insert into t_inventory_log(sku, delta, after_stock, reason, operator) values (?, ?, ?, ?, ?)",
                sku, delta, afterStock, reason, operator);
    }

    int current(String sku) {
        return db.queryForObject("select available_stock from t_inventory_sku where sku = ?", Integer.class, sku);
    }

    int versionOf(String sku) {
        Integer version = db.queryForObject("select version from t_inventory_sku where sku = ?", Integer.class, sku);
        SupplierErrors.notFound(version != null, "SKU 不存在: " + sku);
        return version;
    }

    /** 供测试与运维核对：指定 SKU 的全部流水。 */
    List<Integer> logDeltas(String sku) {
        return db.queryForList("select delta from t_inventory_log where sku = ? order by id", Integer.class, sku);
    }
}
