package com.ecommerce.supplier;

import com.ecommerce.common.ApiResponse;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.bind.annotation.*;

/**
 * 基于 Web 的库存查询、出入库与 SKU 维护（分工 5 必做项）。
 *
 * 说明：
 * - V1 的 t_inventory_sku 暂无供应商归属字段，V4（分工 4 / 5）落地 supplier 表与
 *   归属字段后，此处按 AuthPrincipal.supplierId 过滤，实现数据隔离。
 * - 操作人暂取 X-Operator 请求头，分工 1 的认证拦截就绪后改为从登录态读取。
 */
@RestController
@RequestMapping("/api/supplier/inventory")
class SupplierInventory {
    record SkuView(String sku, String name, String category, BigDecimal price,
                   int availableStock, int safetyStock, int version, boolean low) {}

    record LogView(long id, String sku, int delta, int afterStock, String reason,
                   String operator, String createdAt) {}

    record StockRequest(Integer quantity, String reason) {}

    record NewSku(String sku, String name, String category, BigDecimal price,
                  Integer stock, Integer safetyStock) {}

    record SkuUpdate(String name, String category, BigDecimal price, Integer safetyStock) {}

    record StockResult(String sku, int afterStock, int version) {}

    private final JdbcTemplate db;
    private final StockLedger ledger;

    SupplierInventory(JdbcTemplate db, StockLedger ledger) {
        this.db = db;
        this.ledger = ledger;
    }

    /** 库存列表 + 名称/SKU 关键字查询，并给出低库存预警标记。 */
    @GetMapping
    ApiResponse<List<SkuView>> list(@RequestParam(required = false) String keyword) {
        StringBuilder sql = new StringBuilder(
                "select sku, product_name, category, unit_price, available_stock, safety_stock, version "
                        + "from t_inventory_sku");
        List<Object> args = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" where sku like ? or product_name like ?");
            args.add("%" + keyword.trim() + "%");
            args.add("%" + keyword.trim() + "%");
        }
        sql.append(" order by sku");
        List<SkuView> rows = db.query(sql.toString(), (rs, n) -> {
            int available = rs.getInt("available_stock");
            int safety = rs.getInt("safety_stock");
            return new SkuView(rs.getString("sku"), rs.getString("product_name"), rs.getString("category"),
                    rs.getBigDecimal("unit_price"), available, safety, rs.getInt("version"), available <= safety);
        }, args.toArray());
        return ApiResponse.ok(rows);
    }

    /** 库存变更流水（审计），默认最近 100 条。 */
    @GetMapping("/logs")
    ApiResponse<List<LogView>> logs(@RequestParam(required = false) String sku) {
        StringBuilder query = new StringBuilder(
                "select id, sku, delta, after_stock, reason, operator, created_at from t_inventory_log");
        List<Object> args = new ArrayList<>();
        if (sku != null && !sku.isBlank()) {
            query.append(" where sku = ?");
            args.add(sku.trim());
        }
        query.append(" order by id desc limit 100");
        List<LogView> rows = db.query(query.toString(), (rs, n) -> new LogView(
                rs.getLong("id"), rs.getString("sku"), rs.getInt("delta"), rs.getInt("after_stock"),
                rs.getString("reason"), rs.getString("operator"),
                String.valueOf(rs.getTimestamp("created_at"))), args.toArray());
        return ApiResponse.ok(rows);
    }

    /** 入库登记（正整数校验），写 t_inventory_log。 */
    @PostMapping("/{sku}/stock-in")
    ApiResponse<StockResult> stockIn(@PathVariable String sku, @RequestBody StockRequest req,
                                     @RequestHeader(value = "X-Operator", defaultValue = "supplier-admin") String operator) {
        SupplierErrors.check(req != null && req.quantity() != null && req.quantity() >= 1, "入库数量必须为正整数");
        exists(sku);
        String reason = req.reason() == null || req.reason().isBlank() ? "补货入库" : req.reason().trim();
        int after = ledger.stockIn(sku, req.quantity(), reason, operator);
        return ApiResponse.ok(new StockResult(sku, after, ledger.versionOf(sku)));
    }

    /** 手工出库确认（发货自动扣减同样走 StockLedger.stockOut）。 */
    @PostMapping("/{sku}/stock-out")
    ApiResponse<StockResult> stockOut(@PathVariable String sku, @RequestBody StockRequest req,
                                      @RequestHeader(value = "X-Operator", defaultValue = "supplier-admin") String operator) {
        SupplierErrors.check(req != null && req.quantity() != null && req.quantity() >= 1, "出库数量必须为正整数");
        exists(sku);
        String reason = req.reason() == null || req.reason().isBlank() ? "手工出库" : req.reason().trim();
        int after = ledger.stockOut(sku, req.quantity(), reason, operator);
        return ApiResponse.ok(new StockResult(sku, after, ledger.versionOf(sku)));
    }

    /** 新增 SKU：防重名（SKU 主键冲突由 DuplicateKeyException 兜底为 409）。 */
    @PostMapping
    ApiResponse<StockResult> create(@RequestBody NewSku in,
                                    @RequestHeader(value = "X-Operator", defaultValue = "supplier-admin") String operator) {
        SupplierErrors.check(in != null && notBlank(in.sku()) && notBlank(in.name()), "SKU 编码与商品名称不能为空");
        SupplierErrors.check(in.price() != null && in.price().signum() > 0, "单价必须大于 0");
        int stock = in.stock() == null ? 0 : in.stock();
        int safety = in.safetyStock() == null ? 10 : in.safetyStock();
        SupplierErrors.check(stock >= 0, "初始库存不能为负数");
        SupplierErrors.check(safety >= 0, "低库存预警值不能为负数");
        SupplierErrors.conflict(nameTaken(in.name().trim(), null) == 0, "商品名称已存在: " + in.name().trim());
        String category = notBlank(in.category()) ? in.category().trim() : "DEFAULT";
        db.update("insert into t_inventory_sku(sku, product_name, category, unit_price, available_stock, safety_stock) "
                + "values (?, ?, ?, ?, ?, ?)", in.sku().trim(), in.name().trim(), category, in.price(), stock, safety);
        if (stock > 0) {
            ledger.writeLog(in.sku().trim(), stock, stock, "新建 SKU 初始库存", operator);
        }
        return ApiResponse.ok(new StockResult(in.sku().trim(), stock, 0));
    }

    /** 编辑 SKU 基础信息（改名防重名）。 */
    @PutMapping("/{sku}")
    ApiResponse<SkuView> update(@PathVariable String sku, @RequestBody SkuUpdate in) {
        exists(sku);
        SupplierErrors.check(in != null && notBlank(in.name()), "商品名称不能为空");
        SupplierErrors.check(in.price() == null || in.price().signum() > 0, "单价必须大于 0");
        SupplierErrors.check(in.safetyStock() == null || in.safetyStock() >= 0, "低库存预警值不能为负数");
        SupplierErrors.conflict(nameTaken(in.name().trim(), sku) == 0, "商品名称已存在: " + in.name().trim());
        db.update("update t_inventory_sku set product_name = ?, category = ?, unit_price = ?, safety_stock = ? where sku = ?",
                in.name().trim(),
                notBlank(in.category()) ? in.category().trim() : "DEFAULT",
                in.price(), in.safetyStock(), sku);
        return ApiResponse.ok(view(sku));
    }

    /**
     * 删除 SKU：有未完成订单（状态未进入 CANCELLED/STORE_REJECTED/REFUNDED/COMPLETED）禁止删除；
     * 已产生库存流水的 SKU 同样禁止删除，以保留审计线索。待 V4/V5 增加软删除或归档表后放开。
     */
    @DeleteMapping("/{sku}")
    ApiResponse<Void> delete(@PathVariable String sku) {
        exists(sku);
        List<String> closed = List.of(
                com.ecommerce.common.status.OrderStatus.CANCELLED.name(),
                com.ecommerce.common.status.OrderStatus.STORE_REJECTED.name(),
                com.ecommerce.common.status.OrderStatus.REFUNDED.name(),
                com.ecommerce.common.status.OrderStatus.COMPLETED.name());
        int open = new NamedParameterJdbcTemplate(db).queryForObject(
                "select count(*) from t_order_item i join t_order o on o.order_no = i.order_no "
                        + "where i.sku = :sku and o.status not in (:closed)",
                java.util.Map.of("sku", sku, "closed", closed), Integer.class);
        SupplierErrors.check(open == 0, "存在未完成订单，禁止删除 SKU " + sku);
        int logs = db.queryForObject("select count(*) from t_inventory_log where sku = ?", Integer.class, sku);
        SupplierErrors.conflict(logs == 0, "SKU " + sku + " 已有库存流水，为保留审计线索禁止删除");
        db.update("delete from t_inventory_sku where sku = ?", sku);
        return ApiResponse.ok(null);
    }

    private void exists(String sku) {
        SupplierErrors.notFound(
                Integer.valueOf(1).equals(db.queryForObject(
                        "select count(*) from t_inventory_sku where sku = ?", Integer.class, sku)),
                "SKU 不存在: " + sku);
    }

    private int nameTaken(String name, String excludeSku) {
        return excludeSku == null
                ? db.queryForObject("select count(*) from t_inventory_sku where product_name = ?", Integer.class, name)
                : db.queryForObject("select count(*) from t_inventory_sku where product_name = ? and sku <> ?",
                        Integer.class, name, excludeSku);
    }

    private SkuView view(String sku) {
        return db.queryForObject(
                "select sku, product_name, category, unit_price, available_stock, safety_stock, version "
                        + "from t_inventory_sku where sku = ?",
                (rs, n) -> {
                    int available = rs.getInt("available_stock");
                    int safety = rs.getInt("safety_stock");
                    return new SkuView(rs.getString("sku"), rs.getString("product_name"), rs.getString("category"),
                            rs.getBigDecimal("unit_price"), available, safety, rs.getInt("version"), available <= safety);
                }, sku);
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
