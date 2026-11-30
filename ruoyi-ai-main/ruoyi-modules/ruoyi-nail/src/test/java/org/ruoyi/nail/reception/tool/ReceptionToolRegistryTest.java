package org.ruoyi.nail.reception.tool;

import cn.hutool.extra.spring.SpringUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.common.chat.model.ChatBudgetExceededException;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.mapper.ReceptionRunStepMapper;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.policy.ReceptionPolicyEngine;
import org.ruoyi.nail.reception.policy.ReceptionPolicyViolationException;
import org.ruoyi.nail.reception.rag.KnowledgeEvidence;
import org.ruoyi.nail.reception.runtime.ReceptionRunContext;
import org.ruoyi.nail.reception.runtime.ReceptionRunContextHolder;
import org.ruoyi.nail.reception.runtime.ReceptionRunStep;
import org.ruoyi.nail.shared.security.NailOperatorContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.env.MapPropertySource;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 工具注册表三重职责验证：预算门禁在业务执行前生效、
 * 每笔调用留审计步（含失败/策略拦截）、审计故障不影响客户链路。
 */
@ExtendWith(MockitoExtension.class)
@Tag("dev")
class ReceptionToolRegistryTest {

    private static final String TENANT = "t1";

    @Mock private ReceptionPolicyEngine policyEngine;
    @Mock private ReceptionRunStepMapper stepMapper;
    @Mock private ReceptionMetrics metrics;
    @Mock private ReceptionTool tool;

    private ReceptionToolRegistry registry;
    private ExecutorService toolExecutor;

    @BeforeEach
    void setUp() {
        toolExecutor = Executors.newSingleThreadExecutor();
        when(tool.capability()).thenReturn(ReceptionCapability.QUERY_PRICE);
        registry = new ReceptionToolRegistry(List.of(tool), policyEngine, stepMapper, metrics,
            new ReceptionProperties(), toolExecutor, null);
    }

    @AfterEach
    void cleanThreadState() {
        ReceptionRunContextHolder.clear();
        toolExecutor.shutdownNow();
    }

    private static ReceptionToolRequest request() {
        return new ReceptionToolRequest(TENANT, "纯色多少钱");
    }

    private static ReceptionToolResult pricedResult() {
        return new ReceptionToolResult("纯色基础款 298 元",
            List.of(new KnowledgeEvidence(1L, 1, "纯色", "基础款价格", "PRICE", 0.9)));
    }

    @Test
    void withoutRunContextBehavesAsPurePassThroughWithoutAudit() {
        when(tool.execute(any())).thenReturn(pricedResult());

        ReceptionToolResult result = registry.execute(ReceptionCapability.QUERY_PRICE, request());

        assertFalse(result.empty());
        verify(stepMapper, never()).insert(any(ReceptionRunStep.class));
    }

    @Test
    void withRunContextEveryCallIsAuditedWithIncrementingStepNo() {
        when(tool.execute(any())).thenReturn(pricedResult());
        ReceptionRunContext context = new ReceptionRunContext(TENANT, "req-0001", 4, 5, Duration.ofSeconds(5));
        context.bindRunId(900L);
        ReceptionRunContextHolder.set(context);

        registry.execute(ReceptionCapability.QUERY_PRICE, request());
        registry.execute(ReceptionCapability.QUERY_PRICE, request());

        ArgumentCaptor<ReceptionRunStep> steps = ArgumentCaptor.forClass(ReceptionRunStep.class);
        verify(stepMapper, times(2)).insert(steps.capture());
        List<ReceptionRunStep> recorded = steps.getAllValues();
        assertEquals(1, recorded.get(0).getStepNo());
        assertEquals(2, recorded.get(1).getStepNo());
        assertEquals("TOOL_CALL", recorded.get(0).getStepType());
        assertEquals("QUERY_PRICE", recorded.get(0).getToolName());
        assertEquals("SUCCESS", recorded.get(0).getStatus());
        assertEquals(900L, recorded.get(0).getRunId());
        assertTrue(recorded.get(0).getInputSummary().contains("纯色"));
        assertTrue(recorded.get(0).getLatencyMs() >= 0);
    }

    @Test
    void exhaustedToolBudgetRejectsBeforeTouchingPolicyOrBusinessLogic() {
        ReceptionRunContext context = new ReceptionRunContext(TENANT, "req-0001", 4, 1, Duration.ofSeconds(5));
        ReceptionRunContextHolder.set(context);

        registry.execute(ReceptionCapability.QUERY_PRICE, request());

        ChatBudgetExceededException failure = assertThrows(ChatBudgetExceededException.class,
            () -> registry.execute(ReceptionCapability.QUERY_PRICE, request()));
        assertTrue(failure.getMessage().contains("QUERY_PRICE"));
        verify(policyEngine, times(1)).requireCapability(any(), any());
        verify(metrics).event("tool_budget_exhausted", TENANT);
    }

    @Test
    void policyViolationIsAuditedAsBlockedAndRethrown() {
        ReceptionRunContext context = new ReceptionRunContext(TENANT, "req-0001", 4, 5, Duration.ofSeconds(5));
        ReceptionRunContextHolder.set(context);
        doThrow(new ReceptionPolicyViolationException("RAG_DISABLED_FOR_TENANT"))
            .when(policyEngine).requireCapability(any(), any());

        assertThrows(ReceptionPolicyViolationException.class,
            () -> registry.execute(ReceptionCapability.QUERY_PRICE, request()));

        ArgumentCaptor<ReceptionRunStep> steps = ArgumentCaptor.forClass(ReceptionRunStep.class);
        verify(stepMapper).insert(steps.capture());
        assertEquals("POLICY_BLOCKED", steps.getValue().getStatus());
        assertEquals("RAG_DISABLED_FOR_TENANT", steps.getValue().getFailureCode());
    }

    @Test
    void toolFailureIsAuditedAsFailedAndRethrown() {
        ReceptionTool failingTool = mock(ReceptionTool.class);
        when(failingTool.capability()).thenReturn(ReceptionCapability.QUERY_PRICE);
        doThrow(new IllegalStateException("datasource gone"))
            .when(failingTool).execute(any());
        registry = new ReceptionToolRegistry(List.of(failingTool), policyEngine, stepMapper, metrics,
            new ReceptionProperties(), toolExecutor, null);

        ReceptionRunContext context = new ReceptionRunContext(TENANT, "req-0001", 4, 5, Duration.ofSeconds(5));
        ReceptionRunContextHolder.set(context);

        assertThrows(IllegalStateException.class,
            () -> registry.execute(ReceptionCapability.QUERY_PRICE, request()));

        ArgumentCaptor<ReceptionRunStep> steps = ArgumentCaptor.forClass(ReceptionRunStep.class);
        verify(stepMapper).insert(steps.capture());
        assertEquals("FAILED", steps.getValue().getStatus());
        assertEquals("IllegalStateException", steps.getValue().getFailureCode());
        assertEquals("THROWN", steps.getValue().getOutputSummary());
    }

    /** 缺池必须构造期失败：同步无超时执行是静默退化，不能留到运行期才发现。 */
    @Test
    void missingToolExecutorFailsFastAtConstruction() {
        IllegalStateException failure = assertThrows(IllegalStateException.class,
            () -> new ReceptionToolRegistry(List.of(tool), policyEngine, stepMapper, metrics,
                new ReceptionProperties(), null, null));

        assertTrue(failure.getMessage().contains("nailReceptionToolExecutor"));
    }

    /**
     * 池线程没有登录上下文：租户必须在提交前快照、在工具线程内恢复并清理。
     * 断言的是真实注册表 + 真实 TenantHelper（不 mock 注册表、不 mock 租户助手），
     * 只补一个 tenant.enable=true 的最小 Spring 上下文，用完立即还原。
     */
    @Test
    void toolThreadSeesTheSameTenantContextAsSubmittingThreadAndCleansUpAfterwards() throws Exception {
        AtomicReference<String> tenantInToolThread = new AtomicReference<>("UNSET");
        ReceptionTool capturing = mock(ReceptionTool.class);
        when(capturing.capability()).thenReturn(ReceptionCapability.QUERY_PRICE);
        when(capturing.execute(any())).thenAnswer(invocation -> {
            tenantInToolThread.set(TenantHelper.getTenantId());
            return pricedResult();
        });
        registry = new ReceptionToolRegistry(List.of(capturing), policyEngine, stepMapper, metrics,
            new ReceptionProperties(), toolExecutor, null);

        GenericApplicationContext context = enableTenantContext();
        try {
            TenantHelper.setDynamic(TENANT);
            String submittingThreadTenant = TenantHelper.getTenantId();

            registry.execute(ReceptionCapability.QUERY_PRICE, request());

            assertEquals(submittingThreadTenant, tenantInToolThread.get(),
                "工具线程必须看到与提交线程一致的租户");
            AtomicReference<String> leftover = new AtomicReference<>("UNSET");
            toolExecutor.submit(() -> leftover.set(TenantHelper.getTenantId())).get();
            assertNull(leftover.get(), "池化线程不得残留上一个 run 的租户上下文");
        } finally {
            TenantHelper.clearDynamic();
            resetTenantContext(context);
        }
    }

    /**
     * 操作人同样要跨线程传播：店员在带登录态的 HTTP 线程"确认预约草稿"，工具跑在池线程上，
     * 池线程没有 Sa-Token 上下文（{@code LoginHelper.getUserId()} 返回 null），
     * 不快照就会把下游的 create_by / operator_id 静默写成 null。
     */
    @Test
    void toolThreadSeesTheSubmittingThreadsOperatorAndCleansUpAfterwards() throws Exception {
        AtomicReference<Long> operatorInToolThread = new AtomicReference<>(-1L);
        ReceptionTool capturing = mock(ReceptionTool.class);
        when(capturing.capability()).thenReturn(ReceptionCapability.QUERY_PRICE);
        when(capturing.execute(any())).thenAnswer(invocation -> {
            operatorInToolThread.set(NailOperatorContext.currentUserId());
            return pricedResult();
        });
        registry = new ReceptionToolRegistry(List.of(capturing), policyEngine, stepMapper, metrics,
            new ReceptionProperties(), toolExecutor, null);

        NailOperatorContext.call(4242L, () -> registry.execute(ReceptionCapability.QUERY_PRICE, request()));

        assertEquals(4242L, operatorInToolThread.get(), "工具线程必须看到与提交线程一致的操作人");
        AtomicReference<Long> leftover = new AtomicReference<>(-1L);
        toolExecutor.submit(() -> leftover.set(NailOperatorContext.currentUserId())).get();
        assertNull(leftover.get(), "池化线程不得残留上一个任务的操作人");
    }

    /**
     * 真实 {@code TenantHelper} 只在 {@code tenant.enable=true} 时才有租户语义：
     * 这里挂一个最小 Spring 上下文提供该属性，测试结束后必须摘除（静态上下文是 JVM 级状态）。
     */
    private static GenericApplicationContext enableTenantContext() {
        GenericApplicationContext context = new GenericApplicationContext();
        context.getEnvironment().getPropertySources()
            .addFirst(new MapPropertySource("reception-tool-tenant-test", Map.of("tenant.enable", "true")));
        context.refresh();
        new SpringUtil().setApplicationContext(context);
        return context;
    }

    private static void resetTenantContext(GenericApplicationContext context) {
        new SpringUtil().setApplicationContext(null);
        context.close();
    }

    @Test
    void slowToolTimesOutAndIsAuditedAsToolTimeout() {
        ReceptionProperties properties = new ReceptionProperties();
        properties.setToolTimeout(Duration.ofMillis(50));
        properties.setToolTimeouts(Map.of());
        ReceptionTool slowTool = mock(ReceptionTool.class);
        when(slowTool.capability()).thenReturn(ReceptionCapability.QUERY_PRICE);
        // 注意：Thread.sleep 可被 cancel(true) 中断，真实下游（JDBC socket / Redis 连接）
        // 不保证响应中断，超时返回后底层调用仍可能跑完并已产生副作用；
        // 本用例只验证等待上限、失败上报与审计语义。
        when(slowTool.execute(any())).thenAnswer(ignored -> {
            Thread.sleep(500);
            return pricedResult();
        });
        registry = new ReceptionToolRegistry(List.of(slowTool), policyEngine, stepMapper, metrics,
            properties, toolExecutor, null);

        ReceptionRunContext context = new ReceptionRunContext(TENANT, "req-0001", 4, 5, Duration.ofSeconds(5));
        ReceptionRunContextHolder.set(context);

        assertThrows(ReceptionToolTimeoutException.class,
            () -> registry.execute(ReceptionCapability.QUERY_PRICE, request()));
        ArgumentCaptor<ReceptionRunStep> steps = ArgumentCaptor.forClass(ReceptionRunStep.class);
        verify(stepMapper).insert(steps.capture());
        assertEquals("TIMED_OUT", steps.getValue().getStatus());
        assertEquals("TOOL_TIMEOUT", steps.getValue().getFailureCode());
        // 未被 run 预算收紧：归因工具自身超时
        verify(metrics).event("tool_timeout", TENANT);
    }

    @Test
    void exhaustedRunDeadlineRejectsToolBeforePolicyAndBusinessLogic() {
        ReceptionRunContext context = new ReceptionRunContext(TENANT, "req-0001", 4, 5, Duration.ZERO);
        ReceptionRunContextHolder.set(context);

        ReceptionToolTimeoutException failure = assertThrows(ReceptionToolTimeoutException.class,
            () -> registry.execute(ReceptionCapability.QUERY_PRICE, request()));

        assertTrue(failure.getMessage().contains("deadline"));
        verify(metrics).event("tool_deadline_exhausted", TENANT);
        verify(policyEngine, never()).requireCapability(any(), any());
        verify(tool, never()).execute(any());
    }

    /**
     * 剩余预算（150ms）小于工具配置（30s）时必须收紧为剩余预算：
     * 否则工具能越过 run 的绝对 deadline，循环仍会被慢 Redis/DB 拖住。
     *
     * <p>归因断言：这里限制上限的是 run 预算而不是工具自身时限，因此上报的是
     * {@code tool_deadline_exhausted}（与工具自身超时的 {@code tool_timeout} 区分开，
     * 否则无法判断该排查工具还是 run 预算配置）。sleep 可被中断，真实 JDBC/Redis
     * 阻塞 IO 不保证响应 cancel(true)，本用例只覆盖等待上限与归因。</p>
     */
    @Test
    void toolTimeoutIsTightenedToRemainingRunBudget() {
        ReceptionProperties properties = new ReceptionProperties();
        properties.setToolTimeout(Duration.ofSeconds(30));
        properties.setToolTimeouts(Map.of("QUERY_PRICE", Duration.ofSeconds(30)));
        ReceptionTool slowTool = mock(ReceptionTool.class);
        when(slowTool.capability()).thenReturn(ReceptionCapability.QUERY_PRICE);
        when(slowTool.execute(any())).thenAnswer(ignored -> {
            Thread.sleep(5000);
            return pricedResult();
        });
        registry = new ReceptionToolRegistry(List.of(slowTool), policyEngine, stepMapper, metrics,
            properties, toolExecutor, null);

        ReceptionRunContext context = new ReceptionRunContext(TENANT, "req-0001", 4, 5, Duration.ofMillis(150));
        ReceptionRunContextHolder.set(context);

        long started = System.nanoTime();
        assertThrows(ReceptionToolTimeoutException.class,
            () -> registry.execute(ReceptionCapability.QUERY_PRICE, request()));
        long elapsedMillis = (System.nanoTime() - started) / 1_000_000;

        assertTrue(elapsedMillis < 2000, "超时必须按剩余预算收紧，实测 " + elapsedMillis + "ms");
        verify(metrics).event("tool_deadline_exhausted", TENANT);
    }

    @Test
    void auditInsertFailureNeverBreaksTheCustomerFlow() {
        doThrow(new RuntimeException("db down")).when(stepMapper).insert(any(ReceptionRunStep.class));
        ReceptionToolResult expected = pricedResult();
        when(tool.execute(any())).thenReturn(expected);
        ReceptionRunContext context = new ReceptionRunContext(TENANT, "req-0001", 4, 5, Duration.ofSeconds(5));
        ReceptionRunContextHolder.set(context);

        ReceptionToolResult result = registry.execute(ReceptionCapability.QUERY_PRICE, request());

        assertEquals(expected.content(), result.content());
        verify(metrics).event("tool_call", TENANT);
    }
}
