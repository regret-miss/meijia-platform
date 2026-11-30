package org.ruoyi.nail.consumer.merge;

import org.ruoyi.nail.consumer.mapper.ConsumerMergeMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Slf4j
@RequiredArgsConstructor
public class ConsumerMergeExpiryJob {
    private final ConsumerMergeMapper mapper;
    private final ConsumerMergeRequestService requests;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${nail.consumer.merge-scan-delay:PT1M}")
    public void run() {
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        mapper.expireTokens(now);
        for (Long id : mapper.expiring(now)) {
            try { requests.expireRequest(id); }
            catch (RuntimeException failure) { log.warn("Merge request expiry will retry, id={}, failureType={}", id, failure.getClass().getSimpleName()); }
        }
    }
}
