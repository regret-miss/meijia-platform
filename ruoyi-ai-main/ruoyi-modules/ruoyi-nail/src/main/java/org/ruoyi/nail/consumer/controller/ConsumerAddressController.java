package org.ruoyi.nail.consumer.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.dto.AddressDetails;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.consumer.service.ConsumerAddressService;
import org.ruoyi.nail.consumer.service.ConsumerMutationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@SaIgnore
@Validated
@RestController
@RequestMapping("/open/nail/addresses")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerAddressController {
    private final ConsumerAddressService addresses;

    @GetMapping
    public R<List<ConsumerAddressService.MaskedAddress>> list(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        return R.ok(addresses.list(principal.consumerId()));
    }

    @GetMapping("/{id}")
    public R<ConsumerAddressService.AddressView> detail(@PathVariable Long id,
        @RequestAttribute(ConsumerWebConfiguration.REQUEST_ID_ATTRIBUTE) String requestId,
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        return R.ok(addresses.detail(principal, id, requestId));
    }

    @PostMapping
    public R<ConsumerMutationService.Receipt> create(@Valid @RequestBody CreateAddress request,
        @RequestHeader("X-Request-Id") String requestId,
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        return R.ok(addresses.create(principal, request.details(), request.isDefault(), requestId));
    }

    @PutMapping("/{id}")
    public R<ConsumerMutationService.Receipt> update(@PathVariable Long id, @Valid @RequestBody UpdateAddress request,
        @RequestHeader("X-Request-Id") String requestId,
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        return R.ok(addresses.update(principal, id, request.details(), request.isDefault(), request.version(), requestId));
    }

    @DeleteMapping("/{id}")
    public R<ConsumerMutationService.Receipt> delete(@PathVariable Long id, @RequestParam @Min(0) int version,
        @RequestHeader("X-Request-Id") String requestId,
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        return R.ok(addresses.delete(principal, id, version, requestId));
    }

    public record CreateAddress(@NotNull @Valid AddressDetails details, boolean isDefault) { }
    public record UpdateAddress(@NotNull @Valid AddressDetails details, boolean isDefault, @NotNull @Min(0) Integer version) { }
}
