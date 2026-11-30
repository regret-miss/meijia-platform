package org.ruoyi.nail.reception.config;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.reception.mapper.ReceptionRunStepMapper;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.observability.ReceptionTraceRecorder;
import org.ruoyi.nail.reception.policy.ReceptionPolicyEngine;
import org.ruoyi.nail.reception.tool.ReceptionCapability;
import org.ruoyi.nail.reception.tool.ReceptionTool;
import org.ruoyi.nail.reception.tool.ReceptionToolRegistry;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("dev")
class ReceptionModuleConfigurationTest {
    @Test
    void defaultsAllowStartup() {
        var check = new ReceptionModuleConfiguration().nailReceptionAgentLoopSafety(new ReceptionProperties());

        assertDoesNotThrow(check::afterSingletonsInstantiated);
    }

    @Test
    void incompleteAgentModeIsRejectedBeforeServingMessages() {
        ReceptionProperties properties = new ReceptionProperties();
        properties.setAgentLoopEnabled(true);
        var check = new ReceptionModuleConfiguration().nailReceptionAgentLoopSafety(properties);

        IllegalStateException failure = assertThrows(IllegalStateException.class,
            check::afterSingletonsInstantiated);

        assertTrue(failure.getMessage().contains("nail.reception.agent-loop-enabled"));
    }

    @Test
    void confirmedBudgetAllowsAgentLoopStartup() {
        ReceptionProperties properties = new ReceptionProperties();
        properties.setAgentLoopEnabled(true);
        properties.setAgentLoopBudgetConfirmed(true);
        var check = new ReceptionModuleConfiguration().nailReceptionAgentLoopSafety(properties);

        assertDoesNotThrow(check::afterSingletonsInstantiated);
    }

    @Test
    void defaultToolTimeoutsSatisfyEveryRegisteredTool() {
        ReceptionProperties properties = new ReceptionProperties();
        var check = new ReceptionModuleConfiguration().nailReceptionToolTimeoutSafety(properties,
            registry(properties, ReceptionCapability.QUERY_PRICE, ReceptionCapability.CREATE_APPOINTMENT));

        assertDoesNotThrow(check::afterSingletonsInstantiated);
    }

    @Test
    void registeredToolWithoutExplicitTimeoutIsRejectedBeforeServingMessages() {
        ReceptionProperties properties = new ReceptionProperties();
        properties.setToolTimeouts(Map.of());
        var check = new ReceptionModuleConfiguration().nailReceptionToolTimeoutSafety(properties,
            registry(properties, ReceptionCapability.QUERY_PRICE));

        IllegalStateException failure = assertThrows(IllegalStateException.class,
            check::afterSingletonsInstantiated);

        assertTrue(failure.getMessage().contains("tool-timeouts"));
        assertTrue(failure.getMessage().contains("QUERY_PRICE"));
    }

    /** 工具超时超过 run 绝对 deadline 时永远无法被兑现，属于必须启动期暴露的配置错误。 */
    @Test
    void toolTimeoutLongerThanRunDeadlineIsRejectedBeforeServingMessages() {
        ReceptionProperties properties = new ReceptionProperties();
        // CREATE_APPOINTMENT 默认 5s：把 run deadline 收到 3s 即构造出"超时大于 deadline"
        properties.setRunDeadline(Duration.ofSeconds(3));
        var check = new ReceptionModuleConfiguration().nailReceptionToolTimeoutSafety(properties,
            registry(properties, ReceptionCapability.CREATE_APPOINTMENT));

        IllegalStateException failure = assertThrows(IllegalStateException.class,
            check::afterSingletonsInstantiated);

        assertTrue(failure.getMessage().contains("run-deadline"));
        assertTrue(failure.getMessage().contains("CREATE_APPOINTMENT"));
    }

    /**
     * runDeadline 必须为正数：非正的 deadline 会让每次 run 一创建就"预算耗尽"，
     * 属于绑定期就该拒绝的配置（jakarta @Min 不支持 Duration，用 HV 的 DurationMin 表达下限）。
     */
    @Test
    void nonPositiveRunDeadlineIsRejectedAtBindingTime() {
        ReceptionProperties properties = new ReceptionProperties();
        properties.setRunDeadline(Duration.ZERO);

        Set<ConstraintViolation<ReceptionProperties>> violations =
            Validation.buildDefaultValidatorFactory().getValidator().validate(properties);

        assertTrue(violations.stream().anyMatch(violation ->
            "runDeadline".equals(violation.getPropertyPath().toString())));
    }

    /**
     * 用真实注册表驱动启动期护栏（与生产同一条装配路径），新增工具自动纳入校验。
     */
    private static ReceptionToolRegistry registry(ReceptionProperties properties,
                                                  ReceptionCapability... capabilities) {
        List<ReceptionTool> tools = Arrays.stream(capabilities)
            .map(ReceptionModuleConfigurationTest::tool).toList();
        ExecutorService toolExecutor = Executors.newSingleThreadExecutor();
        return new ReceptionToolRegistry(tools, mock(ReceptionPolicyEngine.class),
            mock(ReceptionRunStepMapper.class), mock(ReceptionMetrics.class), properties, toolExecutor,
            mock(ReceptionTraceRecorder.class));
    }

    private static ReceptionTool tool(ReceptionCapability capability) {
        ReceptionTool tool = mock(ReceptionTool.class);
        when(tool.capability()).thenReturn(capability);
        return tool;
    }
}
