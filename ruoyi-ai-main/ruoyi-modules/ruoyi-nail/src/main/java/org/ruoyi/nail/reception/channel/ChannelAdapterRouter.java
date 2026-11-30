package org.ruoyi.nail.reception.channel;

import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class ChannelAdapterRouter {
    private final Map<String, ChannelAdapter> adapters;

    public ChannelAdapterRouter(List<ChannelAdapter> adapters) {
        this.adapters = adapters.stream().collect(Collectors.toUnmodifiableMap(
            adapter -> adapter.channelCode().toUpperCase(Locale.ROOT), Function.identity(),
            (left, right) -> left));
    }

    public ChannelAdapter require(String channelCode) {
        String normalized = channelCode == null ? "" : channelCode.trim().toUpperCase(Locale.ROOT);
        ChannelAdapter adapter = adapters.get(normalized);
        if (adapter == null) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_CALLBACK_INVALID, "未知渠道");
        }
        return adapter;
    }
}

