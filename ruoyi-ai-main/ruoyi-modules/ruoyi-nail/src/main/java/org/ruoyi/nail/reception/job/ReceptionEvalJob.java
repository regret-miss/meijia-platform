package org.ruoyi.nail.reception.job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.dto.ReceptionEvalResultVo;
import org.ruoyi.nail.reception.service.ReceptionEvalService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 回归评测定时任务：eval-enabled 开启后按周期重放回归用例。
 *
 * <p>重放会真实消耗模型 token，因此默认关闭；开启前应确认预算与用例量。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReceptionEvalJob {

    private final ReceptionEvalService evalService;
    private final ReceptionProperties properties;

    @Scheduled(fixedDelayString = "${nail.reception.eval-interval:PT1H}")
    public void run() {
        if (!properties.isEvalEnabled()) {
            return;
        }
        try {
            List<ReceptionEvalResultVo> results = evalService.runAllTenants();
            long passed = results.stream().filter(ReceptionEvalResultVo::isPassed).count();
            log.info("Reception eval finished, cases={}, passed={}, failed={}",
                results.size(), passed, results.size() - passed);
        } catch (RuntimeException failure) {
            log.warn("Reception eval job failed, type={}", failure.getClass().getSimpleName());
        }
    }
}