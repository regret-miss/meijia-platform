package org.ruoyi.nail.reception.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.channel.wechatmp.WechatMpChannelAdapter;
import org.ruoyi.nail.reception.service.ReceptionWebhookService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 微信公众号（服务号 / 订阅号）开发者服务器回调入口。
 *
 * <p>在微信公众平台「开发 -> 基本配置 -> 服务器配置」中将服务器地址（URL）配置为：
 * {@code https://<域名>/nail/channels/wechat-mp/<routeKey>/callback}</p>
 */
@SaIgnore
@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/channels/wechat-mp")
public class WechatMpChannelWebhookController {

    private final WechatMpChannelAdapter adapter;
    private final ReceptionWebhookService webhookService;

    @GetMapping(value = {"/{routeKey}/verify", "/{routeKey}/callback"},
        produces = MediaType.TEXT_PLAIN_VALUE)
    public String verify(@PathVariable String routeKey,
                         @RequestParam(value = "signature", required = false) String signature,
                         @RequestParam(value = "timestamp", required = false) String timestamp,
                         @RequestParam(value = "nonce", required = false) String nonce,
                         @RequestParam(value = "echostr", required = false) String echostr) {
        return adapter.verifyUrl(routeKey, signature, timestamp, nonce, echostr);
    }

    @PostMapping(value = "/{routeKey}/callback",
        consumes = {MediaType.TEXT_XML_VALUE, MediaType.APPLICATION_XML_VALUE, MediaType.TEXT_PLAIN_VALUE},
        produces = MediaType.TEXT_PLAIN_VALUE)
    public String callback(@PathVariable String routeKey,
                           @RequestParam(value = "signature", required = false) String signature,
                           @RequestParam(value = "msg_signature", required = false) String msgSignature,
                           @RequestParam(value = "timestamp", required = false) String timestamp,
                           @RequestParam(value = "nonce", required = false) String nonce,
                           @RequestParam(value = "encrypt_type", required = false) String encryptType,
                           @RequestBody String payload,
                           HttpServletRequest request) {
        Map<String, String> headers = new LinkedHashMap<>();
        Collections.list(request.getHeaderNames()).forEach(name ->
            headers.put(name.toLowerCase(Locale.ROOT), request.getHeader(name)));
        headers.put("signature", signature == null ? "" : signature);
        headers.put("msg_signature", msgSignature == null ? "" : msgSignature);
        headers.put("timestamp", timestamp == null ? "" : timestamp);
        headers.put("nonce", nonce == null ? "" : nonce);
        headers.put("encrypt_type", encryptType == null ? "" : encryptType);
        webhookService.accept(WechatMpChannelAdapter.CHANNEL_CODE, routeKey, Map.copyOf(headers), payload);
        return "success";
    }
}
