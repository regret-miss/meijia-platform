package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.reception.ai.ReceptionContextAssembler;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailReceptionEvalResult;
import org.ruoyi.nail.reception.domain.NailReceptionRegressionCase;
import org.ruoyi.nail.reception.dto.ReceptionEvalResultVo;
import org.ruoyi.nail.reception.mapper.NailReceptionEvalResultMapper;
import org.ruoyi.nail.reception.mapper.NailReceptionRegressionCaseMapper;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.runtime.ReceptionRunContext;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 回归评测执行器：把人工修正沉淀的回归用例（{@link NailReceptionRegressionCase}）
 * 重放到当前路由管线，对比期望路由与回复相似度，产出可复盘的评测结果。
 *
 * <p>重放会真实调用模型（路由决策中的分类器/生成路径），因此：</p>
 * <ul>
 *   <li>默认关闭（{@code eval-enabled=false}），定时任务仅在显式开启后执行；</li>
 *   <li>单次重放按租户限量（{@code eval-batch-size}）；</li>
 *   <li>每次重放都构造独立 {@link ReceptionRunContext} 携带预算，防止重放触发无护栏的模型循环。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReceptionEvalService {

    private final NailReceptionRegressionCaseMapper regressionMapper;
    private final ReceptionIntentRouter router;
    private final ReceptionProperties properties;
    private final ReceptionMetrics metrics;
    private final TenantFeatureGuard featureGuard;
    private final NailReceptionEvalResultMapper evalResultMapper;
    private final ObjectMapper objectMapper;

    /** 管理端手动触发：对当前租户执行全部 ACTIVE 回归用例。 */
    public List<ReceptionEvalResultVo> runCurrentTenant() {
        String tenantId = featureGuard.requireFeature(NailConstants.FEATURE_RECEPTION);
        return run(tenantId);
    }

    public List<ReceptionEvalResultVo> run(String tenantId) {
        // 重放会触发租户行级过滤的各类查询，必须把整个用例加载与执行放进租户上下文
        return TenantHelper.dynamic(tenantId, () -> {
            List<NailReceptionRegressionCase> cases = regressionMapper.selectList(
                Wrappers.<NailReceptionRegressionCase>lambdaQuery()
                    .eq(NailReceptionRegressionCase::getTenantId, tenantId)
                    .eq(NailReceptionRegressionCase::getStatus, "ACTIVE")
                    .orderByAsc(NailReceptionRegressionCase::getId)
                    .last("limit " + properties.getEvalBatchSize()));
            return runCases(tenantId, cases);
        });
    }

    /** 定时任务入口：对全部含 ACTIVE 用例的租户按租户分组执行。 */
    public List<ReceptionEvalResultVo> runAllTenants() {
        if (!properties.isEvalEnabled()) {
            return List.of();
        }
        // 跨租户扫描必须在 ignore 下执行，逐租户重放再回到各自的租户上下文
        List<NailReceptionRegressionCase> cases = TenantHelper.ignore(() -> regressionMapper.selectList(
            Wrappers.<NailReceptionRegressionCase>lambdaQuery()
                .eq(NailReceptionRegressionCase::getStatus, "ACTIVE")
                .orderByAsc(NailReceptionRegressionCase::getId)
                .last("limit " + properties.getEvalBatchSize())));
        Map<String, List<NailReceptionRegressionCase>> byTenant = new HashMap<>();
        for (NailReceptionRegressionCase item : cases) {
            byTenant.computeIfAbsent(item.getTenantId(), ignored -> new ArrayList<>()).add(item);
        }
        List<ReceptionEvalResultVo> results = new ArrayList<>();
        byTenant.forEach((tenantId, tenantCases) ->
            results.addAll(TenantHelper.dynamic(tenantId, () -> runCases(tenantId, tenantCases))));
        return results;
    }

    private List<ReceptionEvalResultVo> runCases(String tenantId, List<NailReceptionRegressionCase> cases) {
        List<ReceptionEvalResultVo> results = new ArrayList<>();
        for (NailReceptionRegressionCase item : cases) {
            long started = System.currentTimeMillis();
            try {
                // 独立预算上下文：请求幂等键由用例 id 派生，重放不推进任何业务草稿
                ReceptionRunContext runContext = new ReceptionRunContext(tenantId,
                    "eval:" + ReceptionHashes.stableRequestId("eval", tenantId, String.valueOf(item.getId())),
                    properties.getModelCallBudget() > 0
                        ? properties.getModelCallBudget()
                        : properties.getAgentLoopMaxSteps() + 1,
                    properties.getMaxToolCalls(),
                    properties.getRunDeadline());
                ReceptionDecision decision = router.decide(tenantId, item.getQuestionMasked(), null, runContext);
                boolean routeMatched = matches(decision.intent(), item.getExpectedRoute());
                double similarity = replySimilarity(decision.reply(), item.getExpectedReplyMasked());
                List<String> violations = trajectoryViolations(decision, properties);
                boolean passed = routeMatched && similarity >= properties.getEvalReplySimilarityThreshold()
                    && violations.isEmpty();
                metrics.event(passed ? "eval_case_passed" : "eval_case_failed", tenantId);
                metrics.event("eval_trajectory_violation", tenantId, violations.size());
                ReceptionEvalResultVo result = ReceptionEvalResultVo.builder()
                    .caseId(item.getId())
                    .questionMasked(item.getQuestionMasked())
                    .expectedRoute(item.getExpectedRoute())
                    .actualRoute(decision.intent())
                    .routeMatched(routeMatched)
                    .replySimilarity(similarity)
                    .passed(passed)
                    .trajectoryViolations(violations)
                    .actualReplyMasked(mask(decision.reply()))
                    .latencyMs(System.currentTimeMillis() - started)
                    .build();
                results.add(result);
                persistEvalResult(tenantId, result);
            } catch (RuntimeException failure) {
                metrics.event("eval_case_error", tenantId);
                log.warn("Reception eval case failed, tenantId={}, caseId={}, type={}",
                    tenantId, item.getId(), failure.getClass().getSimpleName());
                ReceptionEvalResultVo result = ReceptionEvalResultVo.builder()
                    .caseId(item.getId())
                    .questionMasked(item.getQuestionMasked())
                    .expectedRoute(item.getExpectedRoute())
                    .actualRoute(null)
                    .routeMatched(false)
                    .replySimilarity(0D)
                    .passed(false)
                    .trajectoryViolations(List.of())
                    .actualReplyMasked("")
                    .latencyMs(System.currentTimeMillis() - started)
                    .error(failure.getClass().getSimpleName())
                    .build();
                results.add(result);
                persistEvalResult(tenantId, result);
            }
        }
        return results;
    }

    /**
     * 结果落库（V059）。表未执行迁移或写入失败时静默降级——
     * 评测主流程不受持久化影响，但会计指标事件供告警。
     */
    private void persistEvalResult(String tenantId, ReceptionEvalResultVo vo) {
        try {
            NailReceptionEvalResult record = new NailReceptionEvalResult();
            record.setTenantId(tenantId);
            record.setCaseId(vo.getCaseId());
            record.setQuestionMasked(vo.getQuestionMasked());
            record.setExpectedRoute(vo.getExpectedRoute());
            record.setActualRoute(vo.getActualRoute());
            record.setRouteMatched(vo.isRouteMatched());
            record.setReplySimilarity(vo.getReplySimilarity());
            record.setPassed(vo.isPassed());
            record.setTrajectoryViolationsJson(toJson(vo.getTrajectoryViolations()));
            record.setActualReplyMasked(vo.getActualReplyMasked());
            record.setLatencyMs(vo.getLatencyMs());
            record.setError(vo.getError() == null ? "" : vo.getError());
            record.setEvalTime(new java.util.Date());
            evalResultMapper.insert(record);
        } catch (RuntimeException failure) {
            metrics.event("eval_persist_failed", tenantId);
            log.warn("Reception eval result persist failed (table applied?), tenantId={}, type={}",
                tenantId, failure.getClass().getSimpleName());
        }
    }

    /** 管理端查询最近评测结果（趋势复盘）。 */
    public List<ReceptionEvalResultVo> recentCurrentTenant(int limit) {
        String tenantId = featureGuard.requireFeature(NailConstants.FEATURE_RECEPTION);
        return recent(tenantId, limit);
    }

    public List<ReceptionEvalResultVo> recent(String tenantId, int limit) {
        int bounded = Math.max(1, Math.min(limit, properties.getEvalBatchSize()));
        return evalResultMapper.selectList(Wrappers.<NailReceptionEvalResult>lambdaQuery()
                .eq(NailReceptionEvalResult::getTenantId, tenantId)
                .orderByDesc(NailReceptionEvalResult::getId)
                .last("limit " + bounded))
            .stream().map(ReceptionEvalService::storedToVo).toList();
    }

    private static ReceptionEvalResultVo storedToVo(NailReceptionEvalResult record) {
        ReceptionEvalResultVo.ReceptionEvalResultVoBuilder builder = ReceptionEvalResultVo.builder()
            .caseId(record.getCaseId())
            .questionMasked(record.getQuestionMasked())
            .expectedRoute(record.getExpectedRoute())
            .actualRoute(record.getActualRoute())
            .routeMatched(Boolean.TRUE.equals(record.getRouteMatched()))
            .replySimilarity(record.getReplySimilarity() == null ? 0D : record.getReplySimilarity())
            .passed(Boolean.TRUE.equals(record.getPassed()))
            .actualReplyMasked(record.getActualReplyMasked())
            .latencyMs(record.getLatencyMs() == null ? 0L : record.getLatencyMs());
        if (record.getError() != null && !record.getError().isBlank()) {
            builder.error(record.getError());
        }
        return builder.build();
    }

    private String toJson(List<String> violations) {
        try {
            return objectMapper.writeValueAsString(violations == null ? List.of() : violations);
        } catch (java.io.IOException failure) {
            return "[]";
        }
    }

    private static boolean matches(String actualRoute, String expectedRoute) {
        return normalize(actualRoute).equals(normalize(expectedRoute));
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    /**
     * 轨迹断言（Promptfoo trajectory assertion 模式）：不只看最终回复，
     * 还校验决策路径是否符合护栏——预算、转人工契约、输出完整性。
     */
    static List<String> trajectoryViolations(ReceptionDecision decision, ReceptionProperties properties) {
        List<String> violations = new ArrayList<>();
        if (decision == null) {
            return List.of("decision-null");
        }
        if (!decision.handoff() && (decision.reply() == null || decision.reply().isBlank())) {
            violations.add("reply-empty");
        }
        if (decision.handoff() && (decision.handoffTrigger() == null || decision.handoffTrigger().isBlank())) {
            violations.add("handoff-trigger-missing");
        }
        List<String> tools = decision.tools() == null ? List.of() : decision.tools();
        if (decision.handoff() && tools.stream().noneMatch(tool -> tool.endsWith("HandoffTask"))) {
            violations.add("handoff-without-createHandoffTask");
        }
        if (tools.size() > properties.getMaxToolCalls()) {
            violations.add("tool-budget-exceeded:tools=" + tools.size());
        }
        if (decision.confidence() < 0D || decision.confidence() > 1D) {
            violations.add("confidence-out-of-range");
        }
        return List.copyOf(violations);
    }

    /** 字符 bigram Dice 相似度：粗细适中、无需外部依赖，用于回归集的轻量回复判定。 */
    static double replySimilarity(String left, String right) {
        String a = compact(left);
        String b = compact(right);
        if (a.equals(b)) {
            return 1D;
        }
        if (a.length() < 2 || b.length() < 2) {
            return 0D;
        }
        Map<String, Integer> aGrams = bigrams(a);
        Map<String, Integer> bGrams = bigrams(b);
        double intersection = 0D;
        double union = 0D;
        for (Map.Entry<String, Integer> entry : aGrams.entrySet()) {
            intersection += Math.min(entry.getValue(), bGrams.getOrDefault(entry.getKey(), 0));
            union += Math.max(entry.getValue(), bGrams.getOrDefault(entry.getKey(), 0));
        }
        for (Map.Entry<String, Integer> entry : bGrams.entrySet()) {
            if (!aGrams.containsKey(entry.getKey())) {
                union += entry.getValue();
            }
        }
        return union <= 0D ? 0D : intersection / union;
    }

    private static Map<String, Integer> bigrams(String value) {
        Map<String, Integer> grams = new HashMap<>();
        for (int index = 0; index < value.length() - 1; index++) {
            grams.merge(value.substring(index, index + 2), 1, Integer::sum);
        }
        return grams;
    }

    private static String compact(String value) {
        return value == null ? ""
            : value.toLowerCase(Locale.ROOT).replaceAll("[\\p{P}\\p{S}\\s]", "");
    }

    private static String mask(String reply) {
        String masked = ReceptionContextAssembler.mask(reply == null ? "" : reply.trim());
        return masked.length() <= 200 ? masked : masked.substring(0, 200);
    }
}