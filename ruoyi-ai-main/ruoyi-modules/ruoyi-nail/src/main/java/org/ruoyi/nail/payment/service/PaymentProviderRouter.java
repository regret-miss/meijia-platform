package org.ruoyi.nail.payment.service;

import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Resolves the payment channel by its {@link PaymentProvider#provider()} name. New prepay traffic
 * follows {@code nail.payment.active-provider}, while refunds/queries/callbacks route by the
 * provider recorded on the payment row, so switching the active channel never strands existing
 * orders on the wrong provider.
 */
public class PaymentProviderRouter {

    private final Map<String, PaymentProvider> providers;

    public PaymentProviderRouter(List<PaymentProvider> providers) {
        this.providers = providers.stream()
            .collect(Collectors.toUnmodifiableMap(PaymentProvider::provider, Function.identity()));
    }

    public Optional<PaymentProvider> find(String name) {
        return Optional.ofNullable(name == null ? null : providers.get(name));
    }

    /** Missing channel configuration is an operator problem, surfaced as 503. */
    public PaymentProvider require(String name) {
        return find(name).orElseThrow(() -> new NailBusinessException(NailErrorCode.PAYMENT_PROVIDER_UNAVAILABLE));
    }
}
