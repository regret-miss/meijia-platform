package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.reception.dto.ReceptionQualitySummaryVo;
import org.ruoyi.nail.reception.mapper.NailReceptionEvalResultMapper;
import org.ruoyi.nail.reception.mapper.ReceptionRunMapper;
import org.ruoyi.nail.reception.runtime.ReceptionRun;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 接待质量看板聚合。试点期数据量小（日级几百条 run），直接查询后在内存聚合；
 * 数据量增长后再下沉到预聚合表。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReceptionQualityService {

    private final ReceptionRunMapper runMapper;
    private final NailReceptionEvalResultMapper evalResultMapper;
    private final TenantFeatureGuard featureGuard;

    public ReceptionQualitySummaryVo summary(LocalDate from, LocalDate to) {
        String tenantId = featureGuard.requireFeature(NailConstants.FEATURE_RECEPTION);
        LocalDate start = from == null ? LocalDate.now().minusDays(7) : from;
        LocalDate end = to == null ? LocalDate.now() : to;
        if (start.isAfter(end)) {
            LocalDate swap = start;
            start = end;
            end = swap;
        }
        java.util.Date windowStart = java.util.Date.from(start.atStartOfDay(ZoneId.systemDefault()).toInstant());
        java.util.Date windowEnd = java.util.Date.from(
            end.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant());

        List<ReceptionRun> runs = runMapper.selectList(Wrappers.<ReceptionRun>lambdaQuery()
            .eq(ReceptionRun::getTenantId, tenantId)
            .ge(ReceptionRun::getCreateTime, windowStart)
            .lt(ReceptionRun::getCreateTime, windowEnd));
        List<Long> latencies = new ArrayList<>();
        long completed = 0L;
        long handoffs = 0L;
        long inputTokens = 0L;
        long outputTokens = 0L;
        for (ReceptionRun run : runs) {
            if (run.getInputToken() != null) {
                inputTokens += run.getInputToken();
            }
            if (run.getOutputToken() != null) {
                outputTokens += run.getOutputToken();
            }
            if (run.getLatencyMs() != null) {
                latencies.add(run.getLatencyMs());
            }
            if ("COMPLETED".equals(run.getStatus())) {
                completed++;
            } else if ("HANDOFF".equals(run.getStatus())) {
                handoffs++;
            }
        }
        long settled = completed + handoffs;
        long avgLatency = latencies.isEmpty() ? 0L
            : Math.round(latencies.stream().mapToLong(Long::longValue).average().orElse(0D));
        long p95Latency = latencies.isEmpty() ? 0L : percentile(latencies, 0.95D);
        double handoffRate = settled == 0 ? 0D : (double) handoffs / settled;

        // eval 趋势表（V059）未执行迁移时降级为 0，不影响看板主指标
        List<org.ruoyi.nail.reception.domain.NailReceptionEvalResult> evals;
        try {
            evals = evalResultMapper.selectList(
                Wrappers.<org.ruoyi.nail.reception.domain.NailReceptionEvalResult>lambdaQuery()
                    .eq(org.ruoyi.nail.reception.domain.NailReceptionEvalResult::getTenantId, tenantId)
                    .ge(org.ruoyi.nail.reception.domain.NailReceptionEvalResult::getEvalTime, windowStart)
                    .lt(org.ruoyi.nail.reception.domain.NailReceptionEvalResult::getEvalTime, windowEnd));
        } catch (RuntimeException missingTable) {
            log.warn("Reception quality summary: eval table unavailable, tenantId={}, type={}",
                tenantId, missingTable.getClass().getSimpleName());
            evals = List.of();
        }
        long evalPassed = evals.stream().filter(item -> Boolean.TRUE.equals(item.getPassed())).count();

        return ReceptionQualitySummaryVo.builder()
            .windowStart(start).windowEnd(end)
            .totalRuns(runs.size())
            .completedRuns(completed).handoffRuns(handoffs)
            .handoffRate(handoffRate)
            .avgLatencyMs(avgLatency).p95LatencyMs(p95Latency)
            .inputTokens(inputTokens).outputTokens(outputTokens)
            .evalTotal(evals.size()).evalPassed(evalPassed)
            .build();
    }

    private static long percentile(List<Long> values, double percentile) {
        List<Long> sorted = values.stream().sorted(Comparator.naturalOrder()).toList();
        int index = Math.max(0, Math.min(sorted.size() - 1, (int) Math.ceil(sorted.size() * percentile) - 1));
        return sorted.get(index);
    }
}