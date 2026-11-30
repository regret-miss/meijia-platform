package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.booking.domain.NailScheduleSlot;
import org.ruoyi.nail.customer.domain.NailCustomerProfile;
import org.ruoyi.nail.customer.mapper.NailCustomerProfileMapper;
import org.ruoyi.nail.reception.ai.ReceptionIntentResult;
import org.ruoyi.nail.reception.domain.NailConversation;
import org.ruoyi.nail.reception.dto.AppointmentDraftVo;
import org.ruoyi.nail.reception.dto.UpdateAppointmentDraftRequest;
import org.ruoyi.nail.reception.mapper.NailConversationMapper;
import org.ruoyi.nail.reception.mapper.NailAppointmentDraftMapper;
import org.ruoyi.nail.reception.domain.NailAppointmentDraft;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.springframework.stereotype.Component;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;

/**
 * 预约流程编排器：把"客户自然语言 → 多轮收集 → 预约草稿"串起来。
 *
 * <p>职责：</p>
 * <ul>
 *   <li>映射 conversationId → channelUserId → customerId</li>
 *   <li>解析模型抽到的槽位（服务/时间）</li>
 *   <li>调用 {@link AppointmentDraftService} 推进草稿状态机</li>
 *   <li>返回明确的"下一步动作"：继续追问 / 待确认 / 已完成</li>
 * </ul>
 *
 * <p>严格原则：槽位缺失或歧义时，返回"追问"而非"硬下单"。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AppointmentFlowOrchestrator {

    private final NailConversationMapper conversationMapper;
    private final NailCustomerProfileMapper customerMapper;
    private final NailAppointmentDraftMapper draftMapper;
    private final AppointmentSlotResolver slotResolver;
    private final AppointmentDraftService draftService;
    private final AppointmentSlotMemory slotMemory;

    /**
     * 判断当前会话是否存在未完成的多轮预约收集状态。
     */
    public boolean hasActiveSession(String tenantId, Long conversationId) {
        if (tenantId == null || conversationId == null || slotMemory == null) {
            return false;
        }
        AppointmentSlotSnapshot prior = slotMemory.load(tenantId, conversationId);
        return prior != null && !prior.isEmpty();
    }

    /**
     * 取消并清理当前会话的预约槽位暂存。
     */
    public void cancelSession(String tenantId, Long conversationId) {
        if (tenantId != null && conversationId != null && slotMemory != null) {
            slotMemory.clear(tenantId, conversationId);
        }
    }

    /**
     * 根据客户在多轮预约中的自由文本回复（如"法式"、"明天下午2点"）补齐缺失槽位并继续编排。
     */
    public StepResult continueWithText(String tenantId, Long conversationId, String rawQuestion,
                                       ReceptionIntentResult classified, String requestId) {
        AppointmentSlotSnapshot prior = slotMemory.load(tenantId, conversationId);
        String serviceType = classified == null ? null : classified.serviceType();
        String timePreference = classified == null ? null : classified.timePreference();
        String technician = classified == null ? null : classified.technician();
        Integer partySize = classified == null ? null : classified.partySize();
        String trimmed = rawQuestion == null ? "" : rawQuestion.trim();
        if (isBlank(serviceType) && isBlank(timePreference) && !trimmed.isEmpty()) {
            if (prior == null || isBlank(prior.serviceType())) {
                serviceType = trimmed;
            } else {
                timePreference = trimmed;
            }
        }
        ReceptionIntentResult intent = new ReceptionIntentResult(
            org.ruoyi.nail.reception.ai.ReceptionIntentCategory.APPOINTMENT_INTENT,
            classified == null ? 0.9D : Math.max(0.85D, classified.confidence()),
            serviceType, timePreference, technician, partySize,
            classified == null ? "多轮预约槽位补充" : classified.reason());
        return orchestrate(tenantId, conversationId, intent, requestId);
    }

    /**
     * 处理一轮预约意图。返回明确的下一步动作。
     */
    public StepResult orchestrate(String tenantId, Long conversationId, ReceptionIntentResult intent,
                                  String requestId) {
        // 1. 客户映射：conversation → channelUserId → customerId
        Long customerId = resolveCustomer(tenantId, conversationId);
        if (customerId == null) {
            return StepResult.askCustomer("您好，为了帮您预约，请先告诉我您的手机号或会员信息。");
        }

        // 2. 槽位解析：合并会话内已收集槽位（客户分轮提供信息不丢失），再交给解析器
        AppointmentSlotSnapshot prior = slotMemory.load(tenantId, conversationId);
        ReceptionIntentResult merged = mergeSlots(prior, intent);
        AppointmentSlotResolver.Resolved resolved = slotResolver.resolve(tenantId, merged);
        if (resolved == null || resolved.serviceVariantId() == null) {
            // 服务解析失败：识别出的候选名称未经确认，不得覆盖快照中已确认的服务；
            // 但时间/技师/人数仍可安全暂存，避免"先时间后服务"场景丢信息
            String confirmedService = prior == null ? null : prior.serviceType();
            slotMemory.save(tenantId, conversationId, new AppointmentSlotSnapshot(
                confirmedService, merged.timePreference(), merged.technician(), merged.partySize()));
            return StepResult.askService("请问您想做哪一款美甲呢？（比如纯色、法式、延长等）");
        }
        if (!resolved.complete()) {
            slotMemory.save(tenantId, conversationId,
                AppointmentSlotSnapshot.merge(prior, new AppointmentSlotSnapshot(
                    merged.serviceType(), merged.timePreference(),
                    merged.technician(), merged.partySize())));
            // 服务已定但可用时段多于一个：列出候选让客户选，绝不静默取最早
            if (!resolved.options().isEmpty()) {
                return StepResult.askTime(slotOptionsReply(resolved.options()));
            }
            return StepResult.askTime("好的，请问您想约哪天、大概什么时间段呢？");
        }
        slotMemory.clear(tenantId, conversationId);

        // 3. 生成/推进草稿
        Integer expectedVersion = currentDraftVersion(tenantId, conversationId);
        UpdateAppointmentDraftRequest update = new UpdateAppointmentDraftRequest(
            expectedVersion, customerId, resolved.serviceVariantId(),
            resolved.technicianId(), resolved.slotId(), buildRemark(merged));
        AppointmentDraftVo draft = draftService.update(conversationId, validRequestId(requestId), update);

        // 4. 回显待确认
        return StepResult.confirm(draft);
    }

    /**
     * conversationId → customerId 映射。找不到返回 null（引导补充客户信息）。
     */
    public Long resolveCustomer(String tenantId, Long conversationId) {
        if (conversationId == null) {
            return null;
        }
        NailConversation conversation = conversationMapper.selectOne(Wrappers.<NailConversation>lambdaQuery()
            .eq(NailConversation::getTenantId, tenantId)
            .eq(NailConversation::getId, conversationId)
            .last("limit 1"), false);
        if (conversation == null || conversation.getChannelUserId() == null) {
            return null;
        }
        NailCustomerProfile profile = customerMapper.selectByChannelUserId(tenantId,
            conversation.getChannelUserId());
        return profile == null ? null : profile.getId();
    }

    /**
     * 合并会话内已收集槽位与本轮意图槽位：本轮识别到的字段优先（客户最新说法），
     * 缺失字段沿用历史快照。technician/partySize 同样参与合并，跨轮不丢失。
     */
    private static ReceptionIntentResult mergeSlots(AppointmentSlotSnapshot prior, ReceptionIntentResult intent) {
        if (prior == null || prior.isEmpty()) {
            return intent;
        }
        String serviceType = isBlank(intent.serviceType()) ? prior.serviceType() : intent.serviceType();
        String timePreference = isBlank(intent.timePreference()) ? prior.timePreference() : intent.timePreference();
        String technician = isBlank(intent.technician()) ? prior.technician() : intent.technician();
        Integer partySize = intent.partySize() == null ? prior.partySize() : intent.partySize();
        return new ReceptionIntentResult(intent.category(), intent.confidence(), serviceType, timePreference,
            technician, partySize, intent.reason());
    }

    /** 候选时段回复："这几个时间段都可以预约：15 日 10:00、15 日 14:00。您想约哪一个呢？" */
    private static String slotOptionsReply(List<NailScheduleSlot> options) {
        StringBuilder reply = new StringBuilder("这几个时间段都可以预约：");
        for (int i = 0; i < options.size(); i++) {
            reply.append(i > 0 ? "、" : "").append(formatSlotTime(options.get(i).getStartTime()));
        }
        reply.append("。您想约哪一个呢？");
        return reply.toString();
    }

    private static String formatSlotTime(Date startTime) {
        if (startTime == null) {
            return "可约时段";
        }
        return startTime.toInstant().atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("d日 HH:mm"));
    }

    /**
     * 技师偏好与人数没有独立草稿列，进 remark 供店员确认时参考；两项都缺省返回空串。
     */
    private static String buildRemark(ReceptionIntentResult merged) {
        StringBuilder remark = new StringBuilder();
        if (!isBlank(merged.technician())) {
            remark.append("技师偏好：").append(merged.technician().trim());
        }
        if (merged.partySize() != null && merged.partySize() > 0) {
            if (remark.length() > 0) {
                remark.append("；");
            }
            remark.append("人数：").append(merged.partySize());
        }
        return remark.toString();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private Integer currentDraftVersion(String tenantId, Long conversationId) {
        NailAppointmentDraft draft = draftMapper.selectOne(Wrappers.<NailAppointmentDraft>lambdaQuery()
            .eq(NailAppointmentDraft::getTenantId, tenantId)
            .eq(NailAppointmentDraft::getConversationId, conversationId)
            .last("limit 1"), false);
        return draft == null ? 0 : draft.getVersion();
    }

    private static String validRequestId(String requestId) {
        try {
            return NailRequestIds.requireValid(requestId);
        } catch (RuntimeException invalid) {
            return "appointment-flow-" + System.nanoTime();
        }
    }

    /**
     * 编排结果：一个明确的下一步动作。
     */
    public record StepResult(Step step, String reply, AppointmentDraftVo draft) {
        public static StepResult askCustomer(String reply) {
            return new StepResult(Step.ASK_CUSTOMER, reply, null);
        }

        public static StepResult askService(String reply) {
            return new StepResult(Step.ASK_SERVICE, reply, null);
        }

        public static StepResult askTime(String reply) {
            return new StepResult(Step.ASK_TIME, reply, null);
        }

        public static StepResult confirm(AppointmentDraftVo draft) {
            String reply = "已为您查到："
                + (draft.serviceName() == null ? "" : draft.serviceName())
                + (draft.variantName() == null ? "" : "（" + draft.variantName() + "）")
                + (draft.appointmentStartTime() == null ? "" : "，时间约 " + draft.appointmentStartTime())
                + "。预约信息已整理，时段尚未锁定，我已转接店员为您确认。";
            return new StepResult(Step.WAIT_CONFIRM, reply, draft);
        }
    }

    public enum Step {
        ASK_CUSTOMER, ASK_SERVICE, ASK_TIME, WAIT_CONFIRM
    }
}
