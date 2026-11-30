package org.ruoyi.nail.social.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.catalog.service.ConsumerCatalogService;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.payment.service.PaymentService;
import org.ruoyi.nail.social.mapper.ConsumerSocialMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@SaIgnore
@RestController
@RequestMapping("/open/nail/cart")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerCartController {
    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final ConsumerSocialMapper mapper;
    private final ConsumerCatalogService catalog;
    private final PaymentService payments;
    private final ObjectMapper objectMapper;

    @GetMapping
    public R<CartSummary> list(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        return R.ok(buildSummary(principal));
    }

    @PostMapping("/items")
    public R<CartSummary> add(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @Valid @RequestBody AddCartRequest body) {
        var detail = catalog.detail(principal.tenantId(), body.productId());
        var sku = detail.skus().stream()
            .filter(s -> s.skuId().equals(body.skuId()))
            .findFirst()
            .orElse(detail.skus().isEmpty() ? null : detail.skus().get(0));
        if (sku == null) {
            return R.fail("商品暂无可售规格");
        }
        int addQty = body.qty() == null || body.qty() < 1 ? 1 : body.qty();
        if (sku.stockQuantity() < addQty) {
            return R.fail("当前规格库存不足（仅剩 " + Math.max(0, sku.stockQuantity()) + " 件）");
        }
        var row = new ConsumerSocialMapper.CartItemRow();
        row.setTenantId(principal.tenantId());
        row.setConsumerId(principal.consumerId());
        row.setProductId(detail.product().productId());
        row.setSkuId(sku.skuId());
        row.setProductName(detail.product().name());
        row.setSkuName(sku.name());
        row.setPriceCent(sku.priceCent());
        row.setImageUrl(body.imageUrl() != null && !body.imageUrl().isBlank()
            ? body.imageUrl()
            : (detail.product().coverUrl() == null ? "" : detail.product().coverUrl()));
        row.setQty(addQty);
        mapper.addCartItem(row);
        return R.ok(buildSummary(principal));
    }

    @PutMapping("/items/{id}")
    public R<CartSummary> update(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable long id,
        @Valid @RequestBody UpdateCartRequest body) {
        if (body.qty() <= 0) {
            mapper.deleteCartItem(principal.tenantId(), principal.consumerId(), id);
        } else {
            mapper.updateCartItem(principal.tenantId(), principal.consumerId(), id, body.qty(), body.checked());
        }
        return R.ok(buildSummary(principal));
    }

    @PutMapping("/check-all")
    public R<CartSummary> checkAll(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestBody CheckAllRequest body) {
        mapper.checkAllCart(principal.tenantId(), principal.consumerId(), body.checked());
        return R.ok(buildSummary(principal));
    }

    @DeleteMapping("/items/{id}")
    public R<CartSummary> remove(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable long id) {
        mapper.deleteCartItem(principal.tenantId(), principal.consumerId(), id);
        return R.ok(buildSummary(principal));
    }

    @DeleteMapping
    public R<CartSummary> clear(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        mapper.clearCart(principal.tenantId(), principal.consumerId());
        return R.ok(buildSummary(principal));
    }

    /**
     * 购物车真实结算下单：从已勾选的购物车明细生成真实 nail_order + nail_order_item，
     * 服务端按 SKU 表权威价格计价并清空已结算购物车；支持可选立即走 MOCK 支付回调完成付款。
     */
    @PostMapping("/checkout")
    @Transactional(rollbackFor = Exception.class)
    public R<CheckoutResult> checkout(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestHeader("X-Request-Id") String requestId,
        @RequestBody(required = false) CheckoutRequest body) throws Exception {
        List<ConsumerSocialMapper.CartItemRow> all = mapper.listCart(principal.tenantId(), principal.consumerId());
        List<ConsumerSocialMapper.CartItemRow> checked = all.stream()
            .filter(r -> Boolean.TRUE.equals(r.getChecked()) && r.getQty() != null && r.getQty() > 0)
            .toList();
        if (checked.isEmpty()) {
            return R.fail("请先勾选要结算的商品");
        }

        long orderId = IdWorker.getId();
        String ts = LocalDateTime.now().format(NO_FMT);
        String rand = String.format("%06d", new Random().nextInt(1_000_000));
        String orderNo = ("LUMI" + ts + rand + "00000000").substring(0, 32);
        String shortNo = ("LM" + ts.substring(4) + rand.substring(0, 4)).substring(0, 16);

        long totalAmount = 0L;
        List<Map<String, Object>> priceLines = new ArrayList<>();
        for (var item : checked) {
            Long authPrice = mapper.findActiveSkuPriceCent(principal.tenantId(), item.getSkuId());
            if (authPrice == null) {
                TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
                return R.fail("「" + item.getProductName() + "」规格已下架或不存在");
            }
            int updated = mapper.decrementSkuStock(principal.tenantId(), item.getSkuId(), item.getQty());
            if (updated == 0) {
                TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
                return R.fail("「" + item.getProductName() + " · " + item.getSkuName() + "」库存不足，请调整数量后重试");
            }
            long unitPrice = authPrice;
            long lineAmount = unitPrice * item.getQty();
            totalAmount += lineAmount;
            priceLines.add(Map.of(
                "productId", String.valueOf(item.getProductId()),
                "skuId", String.valueOf(item.getSkuId()),
                "name", item.getProductName() + " · " + item.getSkuName(),
                "imageUrl", item.getImageUrl() == null ? "" : item.getImageUrl(),
                "unitAmount", unitPrice,
                "quantity", item.getQty(),
                "amount", lineAmount
            ));
        }

        var ext = mapper.findProfileExt(principal.consumerId());
        String displayName = mapper.findDisplayName(principal.consumerId());
        String recipient = (body != null && body.recipient() != null && !body.recipient().isBlank())
            ? body.recipient().trim()
            : (displayName != null ? displayName : "LUMI体验官");
        String phone = (body != null && body.phone() != null && !body.phone().isBlank())
            ? body.phone().trim()
            : (ext != null && ext.getPhone() != null ? ext.getPhone() : "");
        String address = (body != null && body.address() != null && !body.address().isBlank())
            ? body.address().trim()
            : (ext != null && ext.getAddress() != null && !ext.getAddress().isBlank()
                ? ext.getAddress()
                : "湖南 · 长沙市岳麓区梅溪湖文化艺术街区");

        String priceSnapshot = objectMapper.writeValueAsString(Map.of(
            "currency", "CNY",
            "itemAmount", totalAmount,
            "totalAmount", totalAmount,
            "items", priceLines
        ));
        String addressSnapshot = objectMapper.writeValueAsString(Map.of(
            "recipient", recipient,
            "phone", phone,
            "address", address
        ));

        mapper.insertRetailOrder(
            orderId, principal.tenantId(), principal.consumerId(),
            orderNo, shortNo, "PENDING_PAYMENT", "UNPAID",
            totalAmount, totalAmount, priceSnapshot, addressSnapshot, requestId
        );

        for (var item : checked) {
            Long authPrice = mapper.findActiveSkuPriceCent(principal.tenantId(), item.getSkuId());
            long unitPrice = authPrice != null ? authPrice : (item.getPriceCent() == null ? 0L : item.getPriceCent());
            String lineName = (item.getProductName() + " " + item.getSkuName()).trim();
            if (lineName.length() > 100) lineName = lineName.substring(0, 100);
            mapper.insertRetailOrderItem(
                IdWorker.getId(), principal.tenantId(), orderId,
                item.getSkuId(), item.getProductId(), lineName,
                unitPrice, item.getQty(), unitPrice * item.getQty()
            );
        }

        mapper.deleteCheckedCartItems(principal.tenantId(), principal.consumerId());

        String finalOrderStatus = "PENDING_PAYMENT";
        String finalPaymentStatus = "UNPAID";
        if (body != null && Boolean.TRUE.equals(body.mockPayNow())) {
            try {
                payments.cashier(principal.tenantId(), principal.consumerId(), orderId, requestId + "-pay");
                var payRes = payments.mockCheckoutPaid(principal.tenantId(), principal.consumerId(), orderId);
                if (payRes != null) {
                    finalOrderStatus = "PAID";
                    finalPaymentStatus = "PAID";
                }
            } catch (Exception ignored) {
                // 保持待支付状态，不影响已生成的真实订单
            }
        }

        return R.ok(new CheckoutResult(
            String.valueOf(orderId), orderNo, shortNo, totalAmount,
            finalOrderStatus, finalPaymentStatus, checked.size()
        ));
    }

    private CartSummary buildSummary(ConsumerPrincipal principal) {
        List<ConsumerSocialMapper.CartItemRow> rows = mapper.listCart(principal.tenantId(), principal.consumerId());
        int totalQty = rows.stream().mapToInt(r -> r.getQty() == null ? 0 : r.getQty()).sum();
        int checkedQty = rows.stream().filter(r -> Boolean.TRUE.equals(r.getChecked()))
            .mapToInt(r -> r.getQty() == null ? 0 : r.getQty()).sum();
        long checkedAmountCent = rows.stream().filter(r -> Boolean.TRUE.equals(r.getChecked()))
            .mapToLong(r -> (r.getPriceCent() == null ? 0L : r.getPriceCent()) * (r.getQty() == null ? 0 : r.getQty())).sum();
        boolean allChecked = !rows.isEmpty() && rows.stream().allMatch(r -> Boolean.TRUE.equals(r.getChecked()));
        List<CartItemView> items = rows.stream().map(r -> new CartItemView(
            String.valueOf(r.getId()), String.valueOf(r.getProductId()), String.valueOf(r.getSkuId()),
            r.getProductName(), r.getSkuName(), r.getPriceCent(), r.getImageUrl(), r.getQty(), Boolean.TRUE.equals(r.getChecked())
        )).toList();
        return new CartSummary(items, totalQty, checkedQty, checkedAmountCent, allChecked);
    }

    public record AddCartRequest(@NotNull Long productId, Long skuId, @Min(1) Integer qty, String imageUrl) {}
    public record UpdateCartRequest(@NotNull Integer qty, boolean checked) {}
    public record CheckAllRequest(boolean checked) {}
    public record CheckoutRequest(String recipient, String phone, String address, Boolean mockPayNow) {}
    public record CheckoutResult(String orderId, String orderNo, String shortNo, long totalAmount,
                                 String orderStatus, String paymentStatus, int itemCount) {}
    public record CartItemView(String id, String productId, String skuId, String productName,
                               String skuName, long priceCent, String imageUrl, int qty, boolean checked) {}
    public record CartSummary(List<CartItemView> items, int totalQty, int checkedQty, long checkedAmountCent, boolean allChecked) {}
}
