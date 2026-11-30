package org.ruoyi.nail.reception.tool;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.booking.dto.AppointmentVo;
import org.ruoyi.nail.booking.dto.CreateAppointmentRequest;
import org.ruoyi.nail.booking.service.AppointmentService;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 预约创建工具（人工确认后执行）。
 *
 * <p><strong>写边界</strong>：本工具只创建"待确认"预约（PENDING_CONFIRM），
 * 绝不调用 {@code AppointmentService.confirm}——预约状态迁移必须由人工确认后的领域服务
 * （{@link org.ruoyi.nail.reception.service.AppointmentDraftService} 的确认流程）执行，
 * 保证配置开关翻转也绕不过人工确认。</p>
 *
 * <p>调用方为 {@code AppointmentDraftService} 的确认流程，草稿（WAIT_CONFIRM）由
 * {@link org.ruoyi.nail.reception.service.AppointmentDraftService} 维护；
 * {@code auto-appointment-enabled=false} 时本工具不产生任何预约写入，只回报"需人工确认"。</p>
 */
@Component
@RequiredArgsConstructor
public class AppointmentCreationTool implements ReceptionTool {
    private static final String MANUAL_CONFIRM_MESSAGE =
        "预约需店员人工确认，已为您保留预约意向，店员会尽快与您确认时段。";

    private final AppointmentService appointmentService;
    private final ReceptionProperties properties;

    @Override
    public ReceptionCapability capability() {
        return ReceptionCapability.CREATE_APPOINTMENT;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public ReceptionToolResult execute(ReceptionToolRequest request) {
        requireComplete(request);
        // 人工闸门（auto-appointment-enabled 的唯一判定点，策略层已放行该能力）：
        // 开关关闭时不得创建预约，草稿仍停在 WAIT_CONFIRM 由店员处理，零业务状态写入；
        // 返回结果带 manualConfirmationRequired 标记，调用方据此走转人工而不是记成预约失败
        if (!properties.isAutoAppointmentEnabled()) {
            return ReceptionToolResult.manualConfirmation(MANUAL_CONFIRM_MESSAGE);
        }
        CreateAppointmentRequest booking = new CreateAppointmentRequest();
        booking.setCustomerId(request.customerId());
        booking.setServiceVariantId(request.serviceVariantId());
        booking.setTechnicianId(request.technicianId());
        booking.setSlotId(request.slotId());
        booking.setRemark(request.remark());
        // 满员时自动转候补，给接待 AI 一个清晰的"已排候补"信号，而非抛错
        AppointmentService.AppointmentOutcome outcome = appointmentService.createWithWaitlistFallback(
            request.requestId() + "-create", booking);
        if (outcome.appointed()) {
            AppointmentVo created = outcome.appointment();
            // 只创建不确认：状态推进（PENDING_CONFIRM → BOOKED）由人工确认后的领域服务负责
            return new ReceptionToolResult("已为您登记预约，待店员确认后生效。", List.of(), created.getId());
        }
        return new ReceptionToolResult("该时段已约满，已为您登记候补，有空位会第一时间通知您。", List.of(), null);
    }

    private static void requireComplete(ReceptionToolRequest request) {
        if (request.customerId() == null || request.serviceVariantId() == null
            || request.technicianId() == null || request.slotId() == null
            || request.requestId() == null || request.requestId().isBlank()) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_APPOINTMENT_DRAFT_INVALID,
                "预约草稿缺少客户、服务、技师或时段");
        }
    }
}