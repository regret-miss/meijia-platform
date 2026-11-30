package org.ruoyi.nail.trade.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.notification.service.OutboxWriter;
import org.ruoyi.nail.shared.NailPageQueries;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.trade.domain.NailOrder;
import org.ruoyi.nail.trade.domain.NailOrderItem;
import org.ruoyi.nail.trade.domain.NailOrderTransition;
import org.ruoyi.nail.trade.domain.NailQuote;
import org.ruoyi.nail.trade.mapper.NailOrderMapper;
import org.ruoyi.nail.trade.mapper.TradeCatalogMapper;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DeadlockLoserDataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * Order lifecycle: creation is idempotent per (tenant, consumer, requestId); amounts are
 * recomputed server-side and drift-checked against the quote hash; design, sizing, price and
 * delivery snapshots are frozen at creation and never updated afterwards.
 */
@Service
public class OrderService {

    /** 管理端订单列表改造前的默认条数：pageSize 缺省时回落，避免 PageQuery 默认的"查全部"。 */
    private static final int DEFAULT_PAGE_SIZE = 50;

    public record CreateRequest(Long quoteId, Long designVersionId, Long handProfileVersionId, Long addressId) {}
    public record OrderView(NailOrder order, List<NailOrderItem> items) {}
    public record CreatedOrder(OrderView view, boolean replayed) {}

    private final NailOrderMapper orders;
    private final TradeCatalogMapper catalog;
    private final QuoteService quotes;
    private final NailOrderStateService states;
    private final OutboxWriter outbox;
    private final TransactionTemplate tx;

    public OrderService(NailOrderMapper orders, TradeCatalogMapper catalog, QuoteService quotes,
        NailOrderStateService states, OutboxWriter outbox, PlatformTransactionManager transactionManager) {
        this.orders = orders;
        this.catalog = catalog;
        this.quotes = quotes;
        this.states = states;
        this.outbox = outbox;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public CreatedOrder create(String tenantId, Long consumerId, CreateRequest request, String requestId) {
        if (request == null || request.quoteId() == null || request.designVersionId() == null
            || request.handProfileVersionId() == null || request.addressId() == null) {
            throw new NailBusinessException(NailErrorCode.TRADE_INPUT_INVALID);
        }
        NailOrder replay = orders.findByCreateRequest(tenantId, consumerId, requestId);
        if (replay != null) return new CreatedOrder(view(replay), true);
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                return tx.execute(status -> createTx(tenantId, consumerId, request, requestId));
            } catch (DeadlockLoserDataAccessException | CannotAcquireLockException retryable) {
                // The losing transaction rolled back; a fresh replay read returns the winner's order.
                NailOrder winner = orders.findByCreateRequest(tenantId, consumerId, requestId);
                if (winner != null) return new CreatedOrder(view(winner), true);
            }
        }
        throw new NailBusinessException(NailErrorCode.TRADE_REQUEST_CONFLICT);
    }

    private CreatedOrder createTx(String tenantId, Long consumerId, CreateRequest request, String requestId) {
        NailOrder replay = orders.findByCreateRequest(tenantId, consumerId, requestId);
        if (replay != null) return new CreatedOrder(view(replay), true);

        NailQuote quote = quotes.requireActive(tenantId, consumerId, request.quoteId());
        List<QuoteService.QuoteLineSnapshot> lines = quotes.lines(quote);
        verifyDesignAndSizing(tenantId, consumerId, request);
        recomputeAndDriftCheck(tenantId, quote, lines);
        TradeCatalogMapper.ConsumerAddressRef address = catalog.consumerAddress(consumerId, request.addressId());
        if (address == null) throw new NailBusinessException(NailErrorCode.CONSUMER_ADDRESS_NOT_FOUND);

        NailOrder order = new NailOrder();
        order.setId(IdWorker.getId());
        order.setTenantId(tenantId);
        order.setConsumerId(consumerId);
        order.setOrderNo("NO" + order.getId());
        order.setShortNo(Long.toString(order.getId(), 36).toUpperCase());
        order.setOrderStatus("PENDING_PAYMENT");
        order.setPaymentStatus("UNPAID");
        order.setFulfillmentStatus("UNASSIGNED");
        order.setAfterSaleStatus("NONE");
        order.setQuoteId(quote.getId());
        order.setDesignVersionId(request.designVersionId());
        order.setHandProfileVersionId(request.handProfileVersionId());
        order.setItemAmount(quote.getItemAmount());
        order.setFeeAmount(quote.getFeeAmount());
        order.setShippingAmount(quote.getShippingAmount());
        order.setTotalAmount(quote.getTotalAmount());
        order.setCurrency(quote.getCurrency());
        order.setDesignSnapshot(designSnapshot(tenantId, request.designVersionId()));
        order.setSizeSnapshot(handSnapshot(tenantId, request.handProfileVersionId()));
        order.setPriceSnapshot(priceSnapshot(quote, lines));
        order.setAddressSnapshot(quotes.writeJson(Map.of("addressId", address.getId(),
            "payloadCipher", address.getPayloadCipher())));
        order.setCreateRequestId(requestId);
        order.setVersion(0);
        try {
            orders.insert(order);
        } catch (DuplicateKeyException raced) {
            // Current read bypasses the REPEATABLE READ snapshot, which may predate the winner's commit.
            NailOrder winner = orders.findWinnerAfterRace(tenantId, consumerId, requestId);
            if (winner != null) return new CreatedOrder(view(winner), true);
            throw new NailBusinessException(NailErrorCode.TRADE_REQUEST_CONFLICT);
        }
        for (QuoteService.QuoteLineSnapshot line : lines) {
            NailOrderItem item = new NailOrderItem();
            item.setId(IdWorker.getId());
            item.setTenantId(tenantId);
            item.setOrderId(order.getId());
            item.setSkuId(line.skuId());
            item.setProductId(productId(tenantId, line.skuId()));
            item.setName(line.name());
            item.setUnitAmount(line.unitAmount());
            item.setQuantity(line.quantity());
            item.setAmount(line.amount());
            orders.insertItem(item);
        }
        if (quotes.consume(tenantId, quote.getId()) != 1) {
            throw new NailBusinessException(NailErrorCode.TRADE_QUOTE_EXPIRED);
        }
        orders.insertTransition(createTransition(order, requestId));
        outbox.append(tenantId, "ORDER_CREATED", String.valueOf(order.getId()),
            Map.of("orderId", order.getId(), "totalAmount", order.getTotalAmount()));
        return new CreatedOrder(view(orders.find(tenantId, order.getId())), false);
    }

    public NailOrder requireOwned(String tenantId, Long consumerId, Long orderId) {
        NailOrder order = orders.find(tenantId, orderId);
        // Cross-consumer reads return 404 to avoid order enumeration.
        if (order == null || !order.getConsumerId().equals(consumerId)) {
            throw new NailBusinessException(NailErrorCode.TRADE_ORDER_NOT_FOUND);
        }
        return order;
    }

    public NailOrder requireTenant(String tenantId, Long orderId) {
        return states.require(tenantId, orderId);
    }

    public NailOrder findByOrderNo(String tenantId, String orderNo) {
        if (tenantId == null || orderNo == null || orderNo.isBlank()) {
            return null;
        }
        return orders.findByOrderNo(tenantId, orderNo.trim());
    }

    @Transactional(rollbackFor = Exception.class)
    public NailOrder cancel(String tenantId, Long consumerId, Long orderId, String requestId, String reason) {
        NailOrder existing = requireOwned(tenantId, consumerId, orderId);
        boolean wasPending = "PENDING_PAYMENT".equals(existing.getOrderStatus());
        NailOrder cancelled = states.apply(tenantId, orderId,
            new NailOrderStateService.Expect("PENDING_PAYMENT", "UNPAID", null, null),
            NailOrderStateService.Change.cancel("CANCELLED", reason),
            "CANCEL", requestId, reason, NailOrderStateService.OPERATOR_CONSUMER, consumerId,
            List.of(new NailOrderStateService.OutboxEvent("ORDER_CANCELLED", String.valueOf(orderId),
                Map.of("orderId", orderId))));
        if (wasPending && "CANCELLED".equals(cancelled.getOrderStatus())) {
            restoreOrderSkuStocks(tenantId, orderId);
        }
        return cancelled;
    }

    /** 系统超时自动关闭未支付订单并回补 SKU 库存。 */
    @Transactional(rollbackFor = Exception.class)
    public NailOrder cancelExpiredUnpaid(String tenantId, Long orderId, int timeoutMinutes) {
        NailOrder existing = orders.find(tenantId, orderId);
        if (existing == null || !"PENDING_PAYMENT".equals(existing.getOrderStatus()) || !"UNPAID".equals(existing.getPaymentStatus())) {
            return existing;
        }
        String reason = "超过 " + timeoutMinutes + " 分钟未支付，系统自动取消";
        String requestId = "auto-close-" + orderId;
        NailOrder cancelled = states.apply(tenantId, orderId,
            new NailOrderStateService.Expect("PENDING_PAYMENT", "UNPAID", null, null),
            NailOrderStateService.Change.cancel("CANCELLED", reason),
            "AUTO_CANCEL", requestId, reason, NailOrderStateService.OPERATOR_SYSTEM, 0L,
            List.of(new NailOrderStateService.OutboxEvent("ORDER_CANCELLED", String.valueOf(orderId),
                Map.of("orderId", orderId, "autoClosed", true))));
        if ("CANCELLED".equals(cancelled.getOrderStatus())) {
            restoreOrderSkuStocks(tenantId, orderId);
        }
        return cancelled;
    }

    private void restoreOrderSkuStocks(String tenantId, Long orderId) {
        List<NailOrderItem> items = orders.items(tenantId, orderId);
        if (items == null) return;
        for (NailOrderItem item : items) {
            if (item.getSkuId() != null && item.getQuantity() != null && item.getQuantity() > 0) {
                orders.restoreSkuStock(tenantId, item.getSkuId(), item.getQuantity());
            }
        }
    }

    public OrderView view(String tenantId, Long orderId) {
        NailOrder order = states.require(tenantId, orderId);
        return view(order);
    }

    public OrderView view(NailOrder order) {
        return new OrderView(order, orders.items(order.getTenantId(), order.getId()));
    }

    public List<NailOrder> listByConsumer(String tenantId, Long consumerId, int limit) {
        return orders.listByConsumer(tenantId, consumerId, Math.min(Math.max(limit, 1), 50));
    }

    /**
     * 管理端订单列表。status 为空时返回全部状态订单（按主键倒序，最新下单排在最前），
     * 避免已支付/制作中/已完成的小程序订单被默认隐藏；传入具体 status 或开启 {@code overdueUnshipped}
     * 时按对应条件组合过滤（AND）。返回标准分页对象（rows/total）。
     */
    public TableDataInfo<NailOrder> listOrders(String tenantId, String status, boolean overdueUnshipped,
        PageQuery pageQuery) {
        String effectiveStatus = status == null || status.isBlank() ? null : status.trim();
        Page<NailOrder> page = orders.selectPageOrders(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(), tenantId, effectiveStatus,
            overdueUnshipped);
        return TableDataInfo.build(page);
    }

    public List<NailOrderTransition> timeline(String tenantId, Long orderId) {
        return orders.timeline(tenantId, orderId);
    }

    private void verifyDesignAndSizing(String tenantId, Long consumerId, CreateRequest request) {
        if (catalog.confirmedDesignVersion(tenantId, request.designVersionId(), consumerId) == null) {
            throw new NailBusinessException(NailErrorCode.TRADE_CONFIRM_REQUIRED);
        }
        TradeCatalogMapper.DesignSnapshotRef hand = catalog.handSnapshot(tenantId, request.handProfileVersionId());
        if (hand == null) throw new NailBusinessException(NailErrorCode.TRADE_CONFIRM_REQUIRED);
    }

    private void recomputeAndDriftCheck(String tenantId, NailQuote quote, List<QuoteService.QuoteLineSnapshot> lines) {
        long recomputed = lines.stream().mapToLong(line -> {
            TradeCatalogMapper.SellableSku sku = catalog.sellableSku(tenantId, line.skuId());
            if (sku == null) throw new NailBusinessException(NailErrorCode.CATALOG_ITEM_NOT_FOUND);
            return sku.getPriceCent() * line.quantity();
        }).sum();
        String recomputedHash = QuoteService.sha256(quotes.canonical(lines));
        if (recomputed != quote.getTotalAmount() || !recomputedHash.equals(quote.getQuoteHash())) {
            throw new NailBusinessException(NailErrorCode.TRADE_PRICE_MISMATCH);
        }
    }

    private String designSnapshot(String tenantId, Long versionId) {
        TradeCatalogMapper.DesignSnapshotRef ref = catalog.designSnapshot(tenantId, versionId);
        return quotes.writeJson(Map.of("designVersionId", versionId,
            "snapshotHash", ref == null ? "" : ref.getSnapshotHash(),
            "source", ref == null ? "" : String.valueOf(ref.getSnapshotJson())));
    }

    private String handSnapshot(String tenantId, Long versionId) {
        TradeCatalogMapper.DesignSnapshotRef ref = catalog.handSnapshot(tenantId, versionId);
        return quotes.writeJson(Map.of("handProfileVersionId", versionId,
            "snapshotHash", ref == null ? "" : ref.getSnapshotHash(),
            "source", ref == null ? "" : String.valueOf(ref.getSnapshotJson())));
    }

    private String priceSnapshot(NailQuote quote, List<QuoteService.QuoteLineSnapshot> lines) {
        return quotes.writeJson(Map.of("quoteId", quote.getId(), "quoteHash", quote.getQuoteHash(),
            "lines", lines, "itemAmount", quote.getItemAmount(), "feeAmount", quote.getFeeAmount(),
            "shippingAmount", quote.getShippingAmount(), "totalAmount", quote.getTotalAmount(),
            "currency", quote.getCurrency()));
    }

    private Long productId(String tenantId, Long skuId) {
        TradeCatalogMapper.SellableSku sku = catalog.sellableSku(tenantId, skuId);
        return sku == null ? null : sku.getProductId();
    }

    private NailOrderTransition createTransition(NailOrder order, String requestId) {
        NailOrderTransition t = new NailOrderTransition();
        t.setId(IdWorker.getId());
        t.setTenantId(order.getTenantId());
        t.setOrderId(order.getId());
        t.setRequestId(requestId);
        t.setRequestHash(NailOrderStateService.sha256(requestId + "|CREATE|" + order.getId()));
        t.setOperation("CREATE");
        t.setOrderTo("PENDING_PAYMENT");
        t.setPaymentTo("UNPAID");
        t.setFulfillmentTo("UNASSIGNED");
        t.setAftersaleTo("NONE");
        t.setOperatorType(NailOrderStateService.OPERATOR_CONSUMER);
        t.setOperatorId(order.getConsumerId());
        return t;
    }
}
