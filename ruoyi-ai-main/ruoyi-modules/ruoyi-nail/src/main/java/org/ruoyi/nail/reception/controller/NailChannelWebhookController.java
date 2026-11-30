package org.ruoyi.nail.reception.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.reception.dto.WebhookAck;
import org.ruoyi.nail.reception.service.ReceptionWebhookService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@SaIgnore
@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/channels")
public class NailChannelWebhookController {
    private final ReceptionWebhookService webhookService;

    @PostMapping(value = "/{channelCode}/{routeKey}/callback",
        consumes = MediaType.APPLICATION_JSON_VALUE)
    public R<WebhookAck> callback(@PathVariable String channelCode, @PathVariable String routeKey,
                                  @RequestBody String payload, HttpServletRequest request) {
        Map<String, String> headers = new LinkedHashMap<>();
        Collections.list(request.getHeaderNames()).forEach(name ->
            headers.put(name.toLowerCase(Locale.ROOT), request.getHeader(name)));
        return R.ok(webhookService.accept(channelCode, routeKey, Map.copyOf(headers), payload));
    }
}

