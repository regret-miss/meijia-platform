package org.ruoyi.nail.payment.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.payment.config.WechatPayProperties;
import org.ruoyi.nail.payment.service.PaymentProvider;
import org.ruoyi.nail.payment.service.PaymentProviderRouter;
import org.ruoyi.nail.payment.service.PaymentService;
import org.ruoyi.nail.payment.service.WechatPaymentProvider;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * WeChat Pay v3 callback intake ({@code /nail/payments/wechat/{routeKey}/notify}). The route key
 * selects the merchant configuration server-side; the request body and its Wechatpay-* signature
 * headers are forwarded verbatim to {@link PaymentService#handleNotification}, which ledgers every
 * attempt before any business effect. Responses follow the WeChat v3 contract
 * ({@code {"code":"SUCCESS"|"FAIL"}}) instead of the platform R envelope, so all exceptions are
 * caught here and the global handler is never reached.
 */
@Slf4j
@SaIgnore
@RestController
@RequestMapping("/nail/payments/wechat")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.payment.wechat", name = "enabled", havingValue = "true")
public class WechatPaymentCallbackController {

    private static final String SUCCESS_BODY = "{\"code\":\"SUCCESS\",\"message\":\"成功\"}";
    private static final String FAIL_BODY = "{\"code\":\"FAIL\",\"message\":\"处理失败\"}";

    private final PaymentService payments;
    private final PaymentProviderRouter providers;
    private final WechatPayProperties properties;

    @PostMapping(value = "/{routeKey}/notify", consumes = MediaType.APPLICATION_JSON_VALUE,
        produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> notify(@PathVariable String routeKey, @RequestBody String payload,
        HttpServletRequest request) {
        // Unknown or misconfigured route: answer FAIL so WeChat retries against a fixed URL never
        // reveals which paths exist.
        WechatPayProperties.Route route = properties.getRoutes().get(routeKey);
        if (route == null || route.getTenantId() == null || route.getTenantId().isBlank()) {
            log.warn("WeChat payment callback for unknown routeKey={}", routeKey);
            return fail(HttpStatus.UNAUTHORIZED);
        }
        Map<String, String> headers = new LinkedHashMap<>();
        Collections.list(request.getHeaderNames()).forEach(name ->
            headers.put(name.toLowerCase(Locale.ROOT), request.getHeader(name)));
        headers.put(WechatPaymentProvider.ROUTE_HEADER, routeKey);
        try {
            PaymentProvider.ProviderNotification notification = new PaymentProvider.ProviderNotification(
                payload, Map.copyOf(headers));
            String outcome = payments.handleNotification(route.getTenantId(), providers.require("WECHAT"),
                notification, null);
            log.info("WeChat payment callback accepted, routeKey={}, outcome={}", routeKey, outcome);
            return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(SUCCESS_BODY);
        } catch (NailBusinessException rejected) {
            log.warn("WeChat payment callback rejected, routeKey={}, code={}", routeKey,
                rejected.getErrorCode().getCode());
            return fail(HttpStatus.INTERNAL_SERVER_ERROR);
        } catch (RuntimeException failure) {
            log.error("WeChat payment callback failed, routeKey={}", routeKey, failure);
            return fail(HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    private ResponseEntity<String> fail(HttpStatus status) {
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(FAIL_BODY);
    }
}
