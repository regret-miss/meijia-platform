package org.ruoyi.nail.aftersale.job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.aftersale.domain.NailAfterSale;
import org.ruoyi.nail.aftersale.mapper.NailAfterSaleMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Stale after-sale watch: periodically lists open cases (APPLIED / PROCESSING /
 * WAITING_CUSTOMER) untouched longer than {@code nail.aftersale.stale-hours} (default 48h, the
 * pilot SLA) and raises a WARN with the case ids. Read-only by design — escalation to a human is
 * the outcome, never an automatic status flip (final business states belong to operators).
 * Cross-tenant scan with per-row tenant context, mirroring the payment sweep pattern.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.trade", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AftersaleStaleWatchJob {

    private final NailAfterSaleMapper sales;

    @Scheduled(fixedDelayString = "${nail.aftersale.stale-watch-delay:PT30M}")
    public void watch() {
        long staleHours = Long.getLong("nail.aftersale.stale-hours", 48L);
        Date before = new Date(System.currentTimeMillis() - staleHours * TimeUnit.HOURS.toMillis(1));
        List<NailAfterSale> stale = sales.findStaleDue(before, 50);
        if (stale.isEmpty()) {
            return;
        }
        String summary = stale.stream()
            .map(sale -> TenantHelper.dynamic(sale.getTenantId(),
                () -> sale.getId() + "@" + sale.getTenantId() + ":" + sale.getStatus()))
            .collect(Collectors.joining(", "));
        log.warn("Stale after-sale cases exceed {}h SLA, count={}, cases={}", staleHours, stale.size(), summary);
    }
}
