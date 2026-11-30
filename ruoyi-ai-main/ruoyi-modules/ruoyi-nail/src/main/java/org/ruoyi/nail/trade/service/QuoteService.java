package org.ruoyi.nail.trade.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.trade.domain.NailQuote;
import org.ruoyi.nail.trade.mapper.NailQuoteMapper;
import org.ruoyi.nail.trade.mapper.TradeCatalogMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * Server-side pricing: the client only sends sku/quantity pairs, amounts are recomputed from the
 * catalog and never trusted. The canonical hash binds quote contents so order creation can
 * detect drift between the quote and current catalog prices.
 */
@Service
@RequiredArgsConstructor
public class QuoteService {

    public static final Duration DEFAULT_VALIDITY = Duration.ofHours(2);

    public record QuoteLine(Long skuId, Integer quantity) {}
    public record QuoteRequest(List<QuoteLine> items) {}
    public record QuoteLineSnapshot(Long skuId, String name, Long unitAmount, Integer quantity, Long amount) {}
    public record QuoteItems(List<QuoteLineSnapshot> lines) {}
    public record QuoteView(Long quoteId, List<QuoteLineSnapshot> lines, long itemAmount, long feeAmount,
        long shippingAmount, long totalAmount, String currency, Date expiresAt) {}

    private final TradeCatalogMapper catalog;
    private final NailQuoteMapper quotes;
    private final ObjectMapper json;

    @Transactional(rollbackFor = Exception.class)
    public QuoteView create(String tenantId, Long consumerId, QuoteRequest request) {
        if (request == null || request.items() == null || request.items().isEmpty() || request.items().size() > 20) {
            throw new NailBusinessException(NailErrorCode.TRADE_INPUT_INVALID);
        }
        List<QuoteLineSnapshot> lines = request.items().stream().map(line -> {
            if (line.skuId() == null || line.quantity() == null || line.quantity() < 1 || line.quantity() > 99) {
                throw new NailBusinessException(NailErrorCode.TRADE_INPUT_INVALID);
            }
            TradeCatalogMapper.SellableSku sku = catalog.sellableSku(tenantId, line.skuId());
            if (sku == null) throw new NailBusinessException(NailErrorCode.CATALOG_ITEM_NOT_FOUND);
            return new QuoteLineSnapshot(sku.getSkuId(), sku.getName(), sku.getPriceCent(), line.quantity(),
                sku.getPriceCent() * line.quantity());
        }).toList();
        long itemAmount = lines.stream().mapToLong(QuoteLineSnapshot::amount).sum();

        NailQuote quote = new NailQuote();
        quote.setId(IdWorker.getId());
        quote.setTenantId(tenantId);
        quote.setConsumerId(consumerId);
        quote.setStatus("ACTIVE");
        quote.setCurrency("CNY");
        quote.setItemAmount(itemAmount);
        quote.setFeeAmount(0L);
        quote.setShippingAmount(0L);
        quote.setTotalAmount(itemAmount);
        quote.setExpiresAt(new Date(System.currentTimeMillis() + DEFAULT_VALIDITY.toMillis()));
        quote.setItems(writeJson(new QuoteItems(lines)));
        quote.setQuoteHash(sha256(canonical(lines)));
        quotes.insert(quote);
        return new QuoteView(quote.getId(), lines, itemAmount, 0L, 0L, itemAmount, quote.getCurrency(),
            quote.getExpiresAt());
    }

    /** Load an ACTIVE quote owned by the consumer; expired or consumed quotes are rejected. */
    public NailQuote requireActive(String tenantId, Long consumerId, Long quoteId) {
        NailQuote quote = quotes.find(tenantId, quoteId);
        if (quote == null || !consumerId.equals(quote.getConsumerId())) {
            throw new NailBusinessException(NailErrorCode.TRADE_QUOTE_NOT_FOUND);
        }
        if (!"ACTIVE".equals(quote.getStatus()) || !quote.getExpiresAt().after(new Date())) {
            throw new NailBusinessException(NailErrorCode.TRADE_QUOTE_EXPIRED);
        }
        return quote;
    }

    public List<QuoteLineSnapshot> lines(NailQuote quote) {
        return readJson(quote.getItems(), QuoteItems.class).lines();
    }

    /** Atomically consume an ACTIVE quote inside the order transaction. */
    public int consume(String tenantId, Long quoteId) {
        return quotes.consume(tenantId, quoteId);
    }

    /** Deterministic canonical form used for both the quote hash and order-time drift detection. */
    public String canonical(List<QuoteLineSnapshot> lines) {
        return lines.stream()
            .map(line -> line.skuId() + ":" + line.unitAmount() + ":" + line.quantity())
            .reduce((a, b) -> a + ";" + b).orElse("");
    }

    public String writeJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot serialize trade JSON", e);
        }
    }

    public <T> T readJson(String source, Class<T> type) {
        try {
            return json.readValue(source, type);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot deserialize trade JSON", e);
        }
    }

    static String sha256(String input) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
