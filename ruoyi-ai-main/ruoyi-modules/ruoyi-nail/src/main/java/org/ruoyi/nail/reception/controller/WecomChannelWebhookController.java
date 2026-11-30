package org.ruoyi.nail.reception.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.channel.ChannelCallbackRequest;
import org.ruoyi.nail.reception.channel.wecom.WecomChannelAdapter;
import org.ruoyi.nail.reception.channel.wecom.WecomPullService;
import org.ruoyi.nail.reception.service.ReceptionWebhookService;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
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
 * 企业微信（微信客服）回调入口。
 * 企微控制台只为一个回调地址：GET（URL 验证）与 POST（消息推送）打到同一路径，
 * 因此 /callback 同时承载 GET 验证与 POST 推送；/verify 仅作为可读别名保留。
 * POST 不做任何外呼：kf 拉取事件交给 WecomPullService 异步处理，先回 success。
 */
@SaIgnore
@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/channels/wecom")
public class WecomChannelWebhookController {

    private final WecomChannelAdapter adapter;
    private final WecomPullService pullService;
    private final ReceptionWebhookService webhookService;

    @GetMapping(value = {"/{routeKey}/verify", "/{routeKey}/callback"},
        produces = MediaType.TEXT_PLAIN_VALUE)
    public String verify(@PathVariable String routeKey,
                         @RequestParam(value = "msg_signature", required = false) String msgSignature,
                         @RequestParam(value = "timestamp", required = false) String timestamp,
                         @RequestParam(value = "nonce", required = false) String nonce,
                         @RequestParam(value = "echostr", required = false) String echostr) {
        return adapter.verifyEcho(routeKey, msgSignature, timestamp, nonce, echostr);
    }

    @PostMapping(value = "/{routeKey}/callback", consumes = {MediaType.TEXT_XML_VALUE,
        MediaType.APPLICATION_XML_VALUE}, produces = MediaType.TEXT_PLAIN_VALUE)
    public String callback(@PathVariable String routeKey,
                           @RequestParam(value = "msg_signature", required = false) String msgSignature,
                           @RequestParam(value = "timestamp", required = false) String timestamp,
                           @RequestParam(value = "nonce", required = false) String nonce,
                           @RequestBody String payload, HttpServletRequest request) {
        Map<String, String> headers = new LinkedHashMap<>();
        Collections.list(request.getHeaderNames()).forEach(name ->
            headers.put(name.toLowerCase(Locale.ROOT), request.getHeader(name)));
        headers.put("msg_signature", msgSignature == null ? "" : msgSignature);
        headers.put("timestamp", timestamp == null ? "" : timestamp);
        headers.put("nonce", nonce == null ? "" : nonce);
        ChannelCallbackRequest callback = new ChannelCallbackRequest(routeKey, Map.copyOf(headers), payload);
        var verification = adapter.verifyCallback(callback);
        if (!verification.verified()) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_CALLBACK_INVALID);
        }
        String callbackToken = adapter.inspectPullEvent(callback).orElse(null);
        if (callbackToken != null) {
            // 异步拉取：游标推进发生在整批落库成功之后，失败由企微重推或定时兜底重拉，不丢消息。
            pullService.requestPull(verification.tenantId(), routeKey, callbackToken);
            return "success";
        }
        webhookService.accept(WecomChannelAdapter.CHANNEL_CODE, routeKey, callback.headers(), payload);
        return "success";
    }
}
