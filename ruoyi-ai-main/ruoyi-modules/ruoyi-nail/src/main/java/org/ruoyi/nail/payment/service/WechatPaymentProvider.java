package org.ruoyi.nail.payment.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wechat.pay.java.core.RSAAutoCertificateConfig;
import com.wechat.pay.java.core.exception.ServiceException;
import com.wechat.pay.java.core.notification.NotificationParser;
import com.wechat.pay.java.core.notification.RequestParam;
import com.wechat.pay.java.service.payments.jsapi.JsapiServiceExtension;
import com.wechat.pay.java.service.payments.jsapi.model.Amount;
import com.wechat.pay.java.service.payments.jsapi.model.Payer;
import com.wechat.pay.java.service.payments.jsapi.model.PrepayRequest;
import com.wechat.pay.java.service.payments.jsapi.model.PrepayWithRequestPaymentResponse;
import com.wechat.pay.java.service.payments.jsapi.model.QueryOrderByOutTradeNoRequest;
import com.wechat.pay.java.service.payments.model.Transaction;
import com.wechat.pay.java.service.refund.RefundService;
import com.wechat.pay.java.service.refund.model.AmountReq;
import com.wechat.pay.java.service.refund.model.CreateRequest;
import com.wechat.pay.java.service.refund.model.QueryByOutRefundNoRequest;
import com.wechat.pay.java.service.refund.model.Refund;
import com.wechat.pay.java.service.refund.model.RefundNotification;
import com.wechat.pay.java.service.refund.model.Status;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.payment.config.WechatPayProperties;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.beans.factory.ObjectProvider;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Real WeChat Pay JSAPI channel built on the official wechatpay-java SDK. One merchant route per
 * tenant; the route key also scopes the callback URL. SDK bundles (platform certificates, HTTP
 * clients) are built lazily per route so a broken/missing configuration fails fast at call time
 * with PAYMENT_ROUTE_INVALID instead of breaking application startup or other channels.
 *
 * <p>Semantics: refunds that WeChat reports as PROCESSING are treated as accepted (funds are
 * committed asynchronously); refund callbacks and the trade bill feed only ledger — reconciliation
 * against daily bills stays manual in P0 (queryDailyBill returns null).
 */
@Slf4j
public class WechatPaymentProvider implements PaymentProvider {

    /** Internal routing header the callback controller injects; never trusted from clients. */
    public static final String ROUTE_HEADER = "x-nail-route-key";
    private static final int DESCRIPTION_MAX_CHARS = 127;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final WechatPayProperties properties;
    private final ObjectProvider<PaymentPayerResolver> payerResolvers;
    private final ObjectMapper json;
    private final Function<WechatPayProperties.Route, SdkBundle> bundleFactory;
    private final Map<String, SdkBundle> bundles = new ConcurrentHashMap<>();

    public WechatPaymentProvider(WechatPayProperties properties, ObjectProvider<PaymentPayerResolver> payerResolvers,
        ObjectMapper json) {
        this(properties, payerResolvers, json, WechatPaymentProvider::buildBundle);
    }

    WechatPaymentProvider(WechatPayProperties properties, ObjectProvider<PaymentPayerResolver> payerResolvers,
        ObjectMapper json, Function<WechatPayProperties.Route, SdkBundle> bundleFactory) {
        this.properties = properties;
        this.payerResolvers = payerResolvers;
        this.json = json;
        this.bundleFactory = bundleFactory;
    }

    @Override
    public String provider() {
        return "WECHAT";
    }

    @Override
    public PrepayResult createPrepay(PrepayCommand command) {
        Map.Entry<String, WechatPayProperties.Route> route = requireRoute(command.tenantId());
        String openid = requireOpenid(command.tenantId(), command.consumerId(), route.getValue().getAppId());
        PrepayRequest request = new PrepayRequest();
        request.setAppid(route.getValue().getAppId());
        request.setMchid(route.getValue().getMchId());
        request.setDescription(abbreviate(command.description(), DESCRIPTION_MAX_CHARS));
        request.setNotifyUrl(route.getValue().getNotifyUrl());
        request.setOutTradeNo(command.orderNo());
        Amount amount = new Amount();
        amount.setTotal(toApiCents(command.amountCents()));
        request.setAmount(amount);
        Payer payer = new Payer();
        payer.setOpenid(openid);
        request.setPayer(payer);
        try {
            PrepayWithRequestPaymentResponse response = bundle(route.getKey()).jsapi().prepayWithRequestPayment(request);
            // The package value ("prepay_id=...") is the stable token; cashier params are re-signed
            // at invocation time so paySign never goes stale inside the prepay validity window.
            return new PrepayResult(response.getPackageVal());
        } catch (RuntimeException failure) {
            throw providerUnavailable("prepay", command.orderNo(), failure);
        }
    }

    @Override
    public boolean verifyNotification(ProviderNotification notification) {
        // WeChat's parser verifies the platform signature and decrypts in one step; re-running it
        // inside parseNotification is stateless and cheap relative to the callback path.
        return parseEvent(notification) != null;
    }

    @Override
    public ProviderEvent parseNotification(ProviderNotification notification) {
        return parseEvent(notification);
    }

    @Override
    public RefundResult refund(RefundCommand command) {
        Map.Entry<String, WechatPayProperties.Route> route = requireRoute(command.tenantId());
        CreateRequest request = new CreateRequest();
        request.setOutTradeNo(command.orderNo());
        request.setOutRefundNo(command.refundNo());
        request.setReason(abbreviate(command.reason(), 80));
        AmountReq amount = new AmountReq();
        amount.setRefund(command.refundCents());
        amount.setTotal(command.totalCents());
        amount.setCurrency("CNY");
        request.setAmount(amount);
        try {
            Refund refund = bundle(route.getKey()).refunds().create(request);
            Status status = refund.getStatus();
            // PROCESSING means WeChat accepted the refund request; funds settle asynchronously.
            boolean accepted = status == Status.SUCCESS || status == Status.PROCESSING;
            if (!accepted) {
                log.error("WeChat refund not accepted, refundNo={}, status={}", command.refundNo(), status);
            }
            return new RefundResult(accepted, refund.getRefundId());
        } catch (ServiceException rejected) {
            // Definitive channel rejection: the refund was NOT accepted. Answer false so the
            // saga fails the refund row and reverts the order.
            log.error("WeChat refund rejected, refundNo={}, code={}, message={}", command.refundNo(),
                rejected.getErrorCode(), rejected.getErrorMessage());
            return new RefundResult(false, null);
        } catch (RuntimeException transport) {
            // Unknown outcome (timeout/connectivity): the channel may or may not have accepted.
            // Throw instead of answering false so the caller keeps the refund APPLYING and the
            // recovery scheduler disambiguates via queryRefund before any resubmission.
            throw providerUnavailable("refund", command.refundNo(), transport);
        }
    }

    @Override
    public RefundQueryResult queryRefund(QueryRefundCommand command) {
        Map.Entry<String, WechatPayProperties.Route> route = requireRoute(command.tenantId());
        QueryByOutRefundNoRequest request = new QueryByOutRefundNoRequest();
        request.setOutRefundNo(command.refundNo());
        try {
            Refund refund = bundle(route.getKey()).refunds().queryByOutRefundNo(request);
            if (refund == null || refund.getStatus() == null) {
                throw providerUnavailable("refund-query", command.refundNo(),
                    new IllegalStateException("empty refund query response"));
            }
            Long refundCents = refund.getAmount() == null || refund.getAmount().getRefund() == null
                ? null : refund.getAmount().getRefund();
            return new RefundQueryResult(refund.getRefundId(), mapRefundStatus(refund.getStatus()), refundCents);
        } catch (ServiceException notFound) {
            // The channel has no record of this out_refund_no: safe to resubmit.
            String code = notFound.getErrorCode() == null ? "" : notFound.getErrorCode();
            if ("RESOURCE_NOT_EXISTS".equals(code) || "NOT_FOUND".equals(code) || "RESOURCE_NOT_EXIST".equals(code)) {
                return new RefundQueryResult(null, "NOT_FOUND", null);
            }
            throw providerUnavailable("refund-query", command.refundNo(), notFound);
        } catch (NailBusinessException stateFailure) {
            throw stateFailure;
        } catch (RuntimeException failure) {
            throw providerUnavailable("refund-query", command.refundNo(), failure);
        }
    }

    private static String mapRefundStatus(Status status) {
        return switch (status) {
            case SUCCESS -> "SUCCESS";
            case PROCESSING -> "PROCESSING";
            case ABNORMAL, CLOSED -> "FAILED";
        };
    }

    @Override
    public QueryResult queryOrder(QueryCommand command) {
        Map.Entry<String, WechatPayProperties.Route> route = requireRoute(command.tenantId());
        QueryOrderByOutTradeNoRequest request = new QueryOrderByOutTradeNoRequest();
        request.setMchid(route.getValue().getMchId());
        request.setOutTradeNo(command.orderNo());
        try {
            Transaction transaction = bundle(route.getKey()).jsapi().queryOrderByOutTradeNo(request);
            if (transaction == null || transaction.getTradeState() == null) {
                throw new NailBusinessException(NailErrorCode.PAYMENT_PROVIDER_UNAVAILABLE);
            }
            return new QueryResult(transaction.getTransactionId(), mapTradeState(transaction.getTradeState()),
                transaction.getTradeState() == Transaction.TradeStateEnum.SUCCESS
                    ? transaction.getAmount().getTotal().longValue() : null);
        } catch (NailBusinessException stateFailure) {
            throw stateFailure;
        } catch (RuntimeException failure) {
            throw providerUnavailable("query", command.orderNo(), failure);
        }
    }

    /** No bill feed in P0: the automated compare contributes nothing and the day stays manual. */
    @Override
    public DailyBill queryDailyBill(String tenantId, String provider, java.time.LocalDate bizDate) {
        log.warn("WeChat bill reconciliation is manual in P0, tenantId={}, bizDate={}", tenantId, bizDate);
        return null;
    }

    @Override
    public Map<String, Object> cashierParams(String tenantId, String prepayToken) {
        Map.Entry<String, WechatPayProperties.Route> routeEntry = requireRoute(tenantId);
        WechatPayProperties.Route route = routeEntry.getValue();
        String timeStamp = String.valueOf(System.currentTimeMillis() / 1000);
        String nonceStr = newNonce();
        String message = route.getAppId() + "\n" + timeStamp + "\n" + nonceStr + "\n" + prepayToken + "\n";
        try {
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(bundle(routeEntry.getKey()).merchantKey());
            signature.update(message.getBytes(StandardCharsets.UTF_8));
            String paySign = Base64.getEncoder().encodeToString(signature.sign());
            return Map.of("timeStamp", timeStamp, "nonceStr", nonceStr, "package", prepayToken,
                "signType", "RSA", "paySign", paySign);
        } catch (Exception broken) {
            throw new IllegalStateException("WeChat cashier signing failed", broken);
        }
    }

    private ProviderEvent parseEvent(ProviderNotification notification) {
        if (notification == null || notification.headers() == null || notification.rawPayload() == null) {
            return null;
        }
        String routeKey = notification.headers().get(ROUTE_HEADER);
        WechatPayProperties.Route route = routeKey == null ? null : properties.getRoutes().get(routeKey);
        if (route == null) {
            return null;
        }
        try {
            JsonNode envelope = json.readTree(notification.rawPayload());
            String eventId = envelope.path("id").asText(null);
            String eventType = envelope.path("event_type").asText("");
            RequestParam params = new RequestParam.Builder()
                .serialNumber(header(notification, "wechatpay-serial"))
                .nonce(header(notification, "wechatpay-nonce"))
                .signature(header(notification, "wechatpay-signature"))
                .timestamp(header(notification, "wechatpay-timestamp"))
                .body(notification.rawPayload())
                .build();
            SdkBundle sdkBundle = bundles.computeIfAbsent(routeKey, key -> bundleFactory.apply(route));
            if (eventType.startsWith("REFUND")) {
                RefundNotification refund = sdkBundle.parser().parse(params, RefundNotification.class);
                Long refundCents = refund.getAmount() == null || refund.getAmount().getRefund() == null
                    ? null : refund.getAmount().getRefund().longValue();
                return new ProviderEvent(eventId, "REFUND", refund.getOutTradeNo(), refundCents,
                    refund.getRefundId(), "REFUND.SUCCESS".equals(eventType));
            }
            Transaction transaction = sdkBundle.parser().parse(params, Transaction.class);
            Long amountCents = null;
            if (transaction.getAmount() != null) {
                Integer cents = transaction.getAmount().getPayerTotal() != null
                    ? transaction.getAmount().getPayerTotal() : transaction.getAmount().getTotal();
                amountCents = cents == null ? null : cents.longValue();
            }
            boolean success = transaction.getTradeState() == Transaction.TradeStateEnum.SUCCESS;
            return new ProviderEvent(eventId, "PAYMENT", transaction.getOutTradeNo(), amountCents,
                transaction.getTransactionId(), success);
        } catch (Exception invalid) {
            // Any verification/decryption/parsing failure means the callback is not trustworthy.
            log.info("WeChat notification rejected, reason={}", invalid.getMessage());
            return null;
        }
    }

    private static String header(ProviderNotification notification, String name) {
        String value = notification.headers().get(name);
        return value == null ? "" : value;
    }

    private static String mapTradeState(Transaction.TradeStateEnum state) {
        return switch (state) {
            case SUCCESS, REFUND -> "PAID"; // REFUND keeps the settlement convergent; refunds ledger separately
            case CLOSED, REVOKED, PAYERROR -> "CLOSED";
            default -> "NOT_PAID";
        };
    }

    private Map.Entry<String, WechatPayProperties.Route> requireRoute(String tenantId) {
        return properties.getRoutes().entrySet().stream()
            .filter(entry -> tenantId != null && tenantId.equals(entry.getValue().getTenantId()))
            .findFirst()
            .or(() -> {
                if (tenantId != null) {
                    log.error("No WeChat pay route configured for tenantId={}", tenantId);
                }
                return java.util.Optional.<Map.Entry<String, WechatPayProperties.Route>>empty();
            })
            .orElseThrow(() -> new NailBusinessException(NailErrorCode.PAYMENT_ROUTE_INVALID));
    }

    private String requireOpenid(String tenantId, Long consumerId, String appId) {
        PaymentPayerResolver resolver = payerResolvers.getIfAvailable();
        String openid = resolver == null ? null : resolver.openid(consumerId, appId);
        if (openid == null || openid.isBlank()) {
            log.error("Missing payer openid for WeChat prepay, tenantId={}, consumerId={}", tenantId, consumerId);
            throw new NailBusinessException(NailErrorCode.PAYMENT_PAYER_MISSING);
        }
        return openid;
    }

    private SdkBundle bundle(String routeKey) {
        return bundles.computeIfAbsent(routeKey, key -> bundleFactory.apply(properties.getRoutes().get(key)));
    }

    private NailBusinessException providerUnavailable(String action, String orderNo, RuntimeException failure) {
        if (failure instanceof ServiceException service) {
            log.error("WeChat {} rejected by channel, orderNo={}, code={}, message={}", action, orderNo,
                service.getErrorCode(), service.getErrorMessage());
        } else {
            log.error("WeChat {} call failed, orderNo={}", action, orderNo, failure);
        }
        return new NailBusinessException(NailErrorCode.PAYMENT_PROVIDER_UNAVAILABLE);
    }

    private static String newNonce() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static String abbreviate(String value, int maxChars) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxChars ? value : value.substring(0, maxChars);
    }

    /** The WeChat API models amounts as int32 cents; a single order beyond that is a ledger error. */
    private static int toApiCents(long cents) {
        return Math.toIntExact(cents);
    }

    private static PrivateKey privateKeyFromPem(String pem) {
        try {
            String base64 = pem.replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", "");
            return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
        } catch (Exception malformed) {
            throw new IllegalStateException("Invalid WeChat merchant private key", malformed);
        }
    }

    /** Lazily built per route; construction fetches platform certificates from the WeChat network. */
    private static SdkBundle buildBundle(WechatPayProperties.Route route) {
        RSAAutoCertificateConfig config = new RSAAutoCertificateConfig.Builder()
            .merchantId(route.getMchId())
            .privateKey(route.getPrivateKey())
            .merchantSerialNumber(route.getMerchantSerialNo())
            .apiV3Key(route.getApiV3Key())
            .build();
        return new SdkBundle(privateKeyFromPem(route.getPrivateKey()),
            new NotificationParser(config),
            new JsapiServiceExtension.Builder().config(config).build(),
            new RefundService.Builder().config(config).build());
    }

    record SdkBundle(PrivateKey merchantKey, NotificationParser parser, JsapiServiceExtension jsapi,
        RefundService refunds) {}
}
