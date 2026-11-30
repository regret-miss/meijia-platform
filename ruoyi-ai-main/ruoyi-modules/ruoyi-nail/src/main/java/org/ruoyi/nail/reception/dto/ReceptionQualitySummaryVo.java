package org.ruoyi.nail.reception.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDate;

/**
 * 接待质量看板聚合（指定时间窗口）。
 * 试点期每天复盘的关键入口：AI 接待量、转人工率、时延与 token 成本、评测通过率。
 */
@Data
@Builder
public class ReceptionQualitySummaryVo {
    private LocalDate windowStart;
    private LocalDate windowEnd;
    private long totalRuns;
    private long completedRuns;
    private long handoffRuns;
    /** 转人工率 0~1（handoffRuns / (handoffRuns + completedRuns)）。 */
    private double handoffRate;
    private long avgLatencyMs;
    private long p95LatencyMs;
    private long inputTokens;
    private long outputTokens;
    private long evalTotal;
    private long evalPassed;
}