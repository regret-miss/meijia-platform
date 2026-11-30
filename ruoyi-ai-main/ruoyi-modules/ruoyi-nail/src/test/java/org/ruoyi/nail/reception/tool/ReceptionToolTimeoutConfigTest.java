package org.ruoyi.nail.reception.tool;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.mapper.ReceptionRunStepMapper;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.observability.ReceptionTraceRecorder;
import org.ruoyi.nail.reception.policy.ReceptionPolicyEngine;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;

import java.lang.reflect.Constructor;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * 工具超时来源校验：由真实装配驱动——类路径扫描出全部 {@link ReceptionTool} 实现并装配成
 * 真实 {@link ReceptionToolRegistry}，再遍历注册表的 capability 断言每个都有显式超时。
 * 手工枚举清单会漏掉新增工具，这里新增工具必须自动进入校验范围。
 */
@Tag("dev")
class ReceptionToolTimeoutConfigTest {

    private static final Duration GLOBAL_DEFAULT = Duration.ofSeconds(9);

    /**
     * 扫描 org.ruoyi.nail.reception.tool 下全部 ReceptionTool 实现并反射装配（下游依赖给 mock）。
     */
    private static List<ReceptionTool> discoveredTools() {
        ClassPathScanningCandidateComponentProvider scanner =
            new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AssignableTypeFilter(ReceptionTool.class));
        List<ReceptionTool> tools = new ArrayList<>();
        for (BeanDefinition candidate : scanner.findCandidateComponents("org.ruoyi.nail.reception.tool")) {
            tools.add(instantiate(candidate.getBeanClassName()));
        }
        return tools;
    }

    private static ReceptionTool instantiate(String className) {
        try {
            Constructor<?> constructor = Class.forName(className).getDeclaredConstructors()[0];
            Object[] dependencies = Arrays.stream(constructor.getParameterTypes())
                .map(ReceptionToolTimeoutConfigTest::dependency)
                .toArray();
            return (ReceptionTool) constructor.newInstance(dependencies);
        } catch (ReflectiveOperationException failed) {
            throw new IllegalStateException("无法装配接待工具: " + className, failed);
        }
    }

    /** 构造参数替身：配置类给真实默认值（超时来源就是它），其余给 mock。 */
    private static Object dependency(Class<?> type) {
        return type == ReceptionProperties.class ? new ReceptionProperties() : mock(type);
    }

    private static ReceptionToolRegistry registry(List<ReceptionTool> tools, ReceptionProperties properties,
                                                 ExecutorService toolExecutor) {
        return new ReceptionToolRegistry(tools, mock(ReceptionPolicyEngine.class),
            mock(ReceptionRunStepMapper.class), mock(ReceptionMetrics.class), properties, toolExecutor,
            mock(ReceptionTraceRecorder.class));
    }

    @Test
    void everyRegisteredToolResolvesItsOwnExplicitTimeout() {
        List<ReceptionTool> tools = discoveredTools();
        assertFalse(tools.isEmpty(), "类路径扫描必须发现已注册工具，否则本测试形同虚设");
        ReceptionProperties properties = new ReceptionProperties();
        // 全局默认刻意设成不会被任何工具命中的值：一旦命中即说明配置回落到全局默认
        properties.setToolTimeout(GLOBAL_DEFAULT);
        ExecutorService toolExecutor = Executors.newSingleThreadExecutor();
        try {
            Set<ReceptionCapability> registered = registry(tools, properties, toolExecutor).registeredCapabilities();
            assertEquals(Set.of(ReceptionCapability.QUERY_PRICE, ReceptionCapability.QUERY_SCHEDULE,
                ReceptionCapability.QUERY_STORE_INFO, ReceptionCapability.QUERY_KNOWLEDGE,
                ReceptionCapability.QUERY_ORDER, ReceptionCapability.QUERY_HAND_PROFILE,
                ReceptionCapability.CREATE_APPOINTMENT), registered,
                "新增工具必须显式纳入本清单并确认其超时来源");

            for (ReceptionCapability capability : registered) {
                String name = capability.name();
                assertNotNull(properties.getToolTimeouts().get(name), "缺少显式超时配置: " + name);
                Duration resolved = properties.resolveToolTimeout(name);
                assertTrue(resolved.toMillis() > 0, name + " 超时必须为正数");
                assertNotEquals(GLOBAL_DEFAULT, resolved, name + " 不得回落到全局默认");
            }
        } finally {
            toolExecutor.shutdownNow();
        }
    }

    @Test
    void explicitToolEntryWinsAndUnknownToolFallsBackToGlobalDefault() {
        ReceptionProperties properties = new ReceptionProperties();
        properties.setToolTimeout(GLOBAL_DEFAULT);
        properties.setToolTimeouts(Map.of("QUERY_PRICE", Duration.ofMillis(150)));

        assertEquals(Duration.ofMillis(150), properties.resolveToolTimeout("QUERY_PRICE"));
        assertEquals(GLOBAL_DEFAULT, properties.resolveToolTimeout("UNREGISTERED_TOOL"));
    }

    /** 扫描到的工具与注册表 capability 必须一一对应：漏注册的工具不会静默逃过超时校验。 */
    @Test
    void scannedToolsMatchRegisteredCapabilities() {
        List<ReceptionTool> tools = discoveredTools();
        Set<ReceptionCapability> declared = tools.stream().map(ReceptionTool::capability)
            .collect(Collectors.toSet());
        assertEquals(tools.size(), declared.size(), "capability 不得重复（重复会在注册表构造期失败）");

        ExecutorService toolExecutor = Executors.newSingleThreadExecutor();
        try {
            Set<ReceptionCapability> registered = registry(tools, new ReceptionProperties(), toolExecutor)
                .registeredCapabilities();
            assertEquals(declared, registered);
            assertEquals(tools.size(), registered.size());
        } finally {
            toolExecutor.shutdownNow();
        }
    }
}