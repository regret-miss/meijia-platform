package org.ruoyi.nail.reception.policy;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.service.ReceptionTenantModeService;
import org.ruoyi.nail.reception.tool.ReceptionCapability;
import org.springframework.stereotype.Component;

import java.util.EnumSet;

@Component
@RequiredArgsConstructor
public class ReceptionPolicyEngine {
    private static final EnumSet<ReceptionCapability> P0_AUTO_CAPABILITIES = EnumSet.of(
        ReceptionCapability.QUERY_PRICE, ReceptionCapability.QUERY_SCHEDULE,
        ReceptionCapability.QUERY_STORE_INFO, ReceptionCapability.QUERY_KNOWLEDGE,
        ReceptionCapability.QUERY_ORDER, ReceptionCapability.QUERY_HAND_PROFILE,
        ReceptionCapability.CREATE_HANDOFF);

    private final ReceptionProperties properties;
    private final ReceptionTenantModeService tenantModeService;

    public void requireRuntimeEnabled() {
        if (!properties.isEnabled()) {
            throw new ReceptionPolicyViolationException("RECEPTION_DISABLED");
        }
    }

    public void requireCapability(ReceptionCapability capability) {
        requireCapability(capability, null);
    }

    public void requireCapability(ReceptionCapability capability, String tenantId) {
        // CREATE_APPOINTMENT 的人工闸门只有一个：AppointmentCreationTool 内的
        // auto-appointment-enabled（开关关闭时零写入并回报"需人工确认"）。在这里拦截会让
        // 那个分支不可达，人工确认路径反而被调用方记成 BOOKING_FAILED。
        // 该能力不对模型暴露（ReceptionToolAdapter 无此工具），调用方只有已完成
        // 草稿状态 + 确认令牌校验的人工流程，因此策略层放行后仍是零自动写入。
        if (capability == ReceptionCapability.CREATE_APPOINTMENT) {
            return;
        }
        if (!P0_AUTO_CAPABILITIES.contains(capability)) {
            throw new ReceptionPolicyViolationException("CAPABILITY_DENIED:" + capability);
        }
        if (capability == ReceptionCapability.QUERY_KNOWLEDGE
            && (properties.isRulesOnly() || !properties.isRagEnabled()
                || (tenantId != null && tenantModeService.isRulesOnly(tenantId)))) {
            throw new ReceptionPolicyViolationException("RAG_DISABLED");
        }
    }
}
