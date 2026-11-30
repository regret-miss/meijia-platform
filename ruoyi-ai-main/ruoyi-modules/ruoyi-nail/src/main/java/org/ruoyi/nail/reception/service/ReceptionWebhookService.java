package org.ruoyi.nail.reception.service;

import lombok.RequiredArgsConstructor;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.organization.service.TenantFeatureService;
import org.ruoyi.nail.reception.channel.CallbackVerification;
import org.ruoyi.nail.reception.channel.ChannelAdapter;
import org.ruoyi.nail.reception.channel.ChannelAdapterRouter;
import org.ruoyi.nail.reception.channel.ChannelCallbackRequest;
import org.ruoyi.nail.reception.channel.ChannelMessage;
import org.ruoyi.nail.reception.dto.WebhookAck;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;

@Service
@RequiredArgsConstructor
public class ReceptionWebhookService {
    private final ChannelAdapterRouter adapterRouter;
    private final ReceptionInboxPersistence inboxPersistence;
    private final ReceptionMessageDispatcher dispatcher;
    private final TenantFeatureService featureService;

    public WebhookAck accept(String channelCode, String routeKey, Map<String, String> headers,
                             String rawPayload) {
        ChannelAdapter adapter = adapterRouter.require(channelCode);
        ChannelCallbackRequest callback = new ChannelCallbackRequest(routeKey, headers, rawPayload);
        CallbackVerification verification = adapter.verifyCallback(callback);
        if (!verification.verified()) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_CALLBACK_INVALID);
        }
        String tenantId = verification.tenantId();
        boolean enabled = TenantHelper.dynamic(tenantId,
            () -> featureService.isEnabled(tenantId, NailConstants.FEATURE_RECEPTION));
        if (!enabled) {
            return new WebhookAck(true, 0, 0);
        }
        List<ChannelMessage> normalized = adapter.normalizeInbound(callback);
        int inserted = 0;
        int duplicates = 0;
        for (ChannelMessage message : normalized) {
            AcceptedInbound accepted = TenantHelper.dynamic(tenantId,
                () -> inboxPersistence.persistInbound(tenantId, adapter.channelCode(), message));
            if (accepted.inserted()) {
                inserted++;
                try {
                    dispatcher.dispatch(tenantId, accepted.messageId());
                } catch (RejectedExecutionException saturated) {
                    // The durable recovery scan will submit this message after capacity is available.
                }
            } else {
                duplicates++;
            }
        }
        return new WebhookAck(true, inserted, duplicates);
    }
}
