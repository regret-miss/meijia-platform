package org.ruoyi.nail.consumer.privacy;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.consumer.mapper.ConsumerPrivacyMapper;
import org.springframework.scheduling.annotation.Scheduled;

@Slf4j
@RequiredArgsConstructor
public class ConsumerPrivacyJob {
    private final ConsumerPrivacyMapper mapper;
    private final ConsumerPrivacyProcessor processor;

    @Scheduled(fixedDelayString = "${nail.consumer.privacy-scan-delay:PT30S}")
    public void run() {
        processor.expire();
        for (Long id : mapper.ready()) {
            try { processor.process(id); }
            catch (RuntimeException failure) {
                log.warn("Consumer privacy request will retry, id={}, failureType={}", id, failure.getClass().getSimpleName());
                processor.recordFailure(id);
            }
        }
    }
}
