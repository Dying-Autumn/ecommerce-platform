package com.ecommerce.supplier;

import com.ecommerce.common.ApiResponse;
import com.ecommerce.common.mq.MessageEnvelope;
import com.ecommerce.common.mq.MqConstants;
import com.ecommerce.common.mq.OrderLineItem;
import com.ecommerce.common.mq.OrderStatusChangedMessage;
import com.ecommerce.common.mq.PurchaseOrderDispatchedMessage;
import com.ecommerce.common.status.OrderStatus;
import com.ecommerce.common.status.PurchaseOrderStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.web.bind.annotation.*;

/**
 * 供应商接单与派送（分工 5 必做项）。
 *
 * 采购单数据当前保存在模块内存中：采购单主表/明细表属于 V3 迁移（分工 3 / 4），
 * 表结构落地后把 store 换成 JdbcTemplate 持久化即可，业务规则不变。
 * 消息消费入口同理：分工 1 的 AMQP 环境就绪后，将 inbound 端点替换为
 * {@code @RabbitListener(queues = MqConstants.QUEUE_PURCHASE_DISPATCHED)}。
 */
@RestController
@RequestMapping("/api/supplier/orders")
class SupplierOrderDesk {
    record PurchaseOrder(String purchaseOrderNo, String orderNo, long supplierId, String customerName,
                         String shippingAddress, Instant expectedArrivalAt, List<OrderLineItem> items,
                         PurchaseOrderStatus status, String logisticsCompany, String trackingNo) {}

    record LineResult(String sku, String productName, int quantity, boolean accepted, String reason) {}

    record AcceptResult(String purchaseOrderNo, String orderNo, PurchaseOrderStatus status,
                        List<LineResult> lines, String orderEvent) {}

    record DeliveryRequest(String logisticsCompany, String trackingNo) {}

    private static final String PRODUCER = "supplier-service";

    private final Map<String, PurchaseOrder> store = new ConcurrentHashMap<>();
    private final StockLedger ledger;
    private final DomainEventPublisher events;

    SupplierOrderDesk(StockLedger ledger, DomainEventPublisher events) {
        this.ledger = ledger;
        this.events = events;
    }

    /**
     * 接收商店拆单消息（当前为开发用注入端点，模拟 MQ 投递；仅存 PENDING 采购单）。
     */
    @PostMapping("/inbound")
    ApiResponse<PurchaseOrder> inbound(@RequestBody PurchaseOrderDispatchedMessage msg) {
        PurchaseOrder po = new PurchaseOrder(msg.purchaseOrderNo(), msg.orderNo(), msg.supplierId(),
                msg.customerName(), msg.shippingAddress(), msg.expectedArrivalAt(),
                msg.items(), PurchaseOrderStatus.PENDING, null, null);
        SupplierErrors.conflict(store.putIfAbsent(msg.purchaseOrderNo(), po) == null, "采购单已存在: " + msg.purchaseOrderNo());
        return ApiResponse.ok(po);
    }

    /** 本供应商的采购单列表（数据隔离：按 supplierId 过滤；接分 1 权限体系后强制取登录主体）。 */
    @GetMapping
    ApiResponse<List<PurchaseOrder>> list(@RequestParam(required = false) Long supplierId) {
        List<PurchaseOrder> rows = store.values().stream()
                .filter(po -> supplierId == null || po.supplierId() == supplierId)
                .sorted(Comparator.comparing(PurchaseOrder::purchaseOrderNo))
                .toList();
        return ApiResponse.ok(rows);
    }

    /**
     * 接单：逐行乐观锁扣减库存。
     * 全部成功 → ACCEPTED；部分成功 → PARTIAL_ACCEPTED；全部失败 → REJECTED（退回商店改派）。
     */
    @PostMapping("/{purchaseOrderNo}/accept")
    ApiResponse<AcceptResult> accept(@PathVariable String purchaseOrderNo,
                                     @RequestHeader(value = "X-Operator", defaultValue = "supplier-admin") String operator) {
        PurchaseOrder po = require(purchaseOrderNo);
        SupplierErrors.conflict(po.status() == PurchaseOrderStatus.PENDING, "采购单已处理，不能重复接单");
        List<LineResult> lines = new ArrayList<>();
        for (OrderLineItem item : po.items()) {
            try {
                int after = ledger.stockOut(item.sku(), item.quantity(), "采购单出库 " + purchaseOrderNo, operator);
                lines.add(new LineResult(item.sku(), item.productName(), item.quantity(), true,
                        "已扣减，剩余 " + after));
            } catch (org.springframework.web.server.ResponseStatusException e) {
                lines.add(new LineResult(item.sku(), item.productName(), item.quantity(), false, e.getReason()));
            }
        }
        boolean allAccepted = lines.stream().allMatch(LineResult::accepted);
        boolean noneAccepted = lines.stream().noneMatch(LineResult::accepted);
        PurchaseOrderStatus status = allAccepted ? PurchaseOrderStatus.ACCEPTED
                : noneAccepted ? PurchaseOrderStatus.REJECTED : PurchaseOrderStatus.PARTIAL_ACCEPTED;
        store.put(purchaseOrderNo, new PurchaseOrder(po.purchaseOrderNo(), po.orderNo(), po.supplierId(),
                po.customerName(), po.shippingAddress(), po.expectedArrivalAt(), po.items(), status, null, null));
        // 全部拒单 → 退回商店已接单态改派；其余 → 供应商已接单
        String orderEvent = noneAccepted
                ? publish(po.orderNo(), OrderStatus.SENT_TO_SUPPLIER, OrderStatus.STORE_ACCEPTED,
                        operator, "供应商拒单退回改派: " + purchaseOrderNo, null)
                : publish(po.orderNo(), OrderStatus.SENT_TO_SUPPLIER, OrderStatus.SUPPLIER_ACCEPTED,
                        operator, "供应商已接单: " + purchaseOrderNo, null);
        return ApiResponse.ok(new AcceptResult(purchaseOrderNo, po.orderNo(), status, lines, orderEvent));
    }

    /** 派送货物：登记物流公司与运单号，采购单流转 SHIPPED，订单事件流转 DELIVERED。 */
    @PostMapping("/{purchaseOrderNo}/deliver")
    ApiResponse<PurchaseOrder> deliver(@PathVariable String purchaseOrderNo, @RequestBody DeliveryRequest req,
                                       @RequestHeader(value = "X-Operator", defaultValue = "supplier-admin") String operator) {
        PurchaseOrder po = require(purchaseOrderNo);
        SupplierErrors.check(req != null && notBlank(req.logisticsCompany()) && notBlank(req.trackingNo()),
                "物流公司与运单号不能为空");
        SupplierErrors.conflict(po.status() == PurchaseOrderStatus.ACCEPTED
                        || po.status() == PurchaseOrderStatus.PARTIAL_ACCEPTED,
                "采购单状态为 " + po.status() + "，不允许发货");
        PurchaseOrder shipped = new PurchaseOrder(po.purchaseOrderNo(), po.orderNo(), po.supplierId(),
                po.customerName(), po.shippingAddress(), po.expectedArrivalAt(), po.items(),
                PurchaseOrderStatus.SHIPPED, req.logisticsCompany().trim(), req.trackingNo().trim());
        store.put(purchaseOrderNo, shipped);
        publish(po.orderNo(), OrderStatus.SUPPLIER_ACCEPTED, OrderStatus.DELIVERED,
                operator, "供应商已发货: " + req.logisticsCompany().trim(), req.trackingNo().trim());
        return ApiResponse.ok(shipped);
    }

    private PurchaseOrder require(String purchaseOrderNo) {
        PurchaseOrder po = store.get(purchaseOrderNo);
        SupplierErrors.notFound(po != null, "采购单不存在: " + purchaseOrderNo);
        return po;
    }

    private String publish(String orderNo, OrderStatus from, OrderStatus to,
                           String operator, String reason, String trackingNo) {
        OrderStatusChangedMessage payload = new OrderStatusChangedMessage(
                orderNo, from, to, operator, reason, trackingNo);
        MessageEnvelope<OrderStatusChangedMessage> envelope =
                MessageEnvelope.of(MqConstants.RK_ORDER_STATUS_PREFIX + to.name().toLowerCase(), PRODUCER, orderNo, payload);
        events.publish(envelope);
        return envelope.eventType() + " -> " + to.name();
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
