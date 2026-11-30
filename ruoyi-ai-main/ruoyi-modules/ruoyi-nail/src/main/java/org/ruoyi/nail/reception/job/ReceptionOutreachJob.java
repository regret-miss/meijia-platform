package org.ruoyi.nail.reception.job;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.customer.domain.NailCustomerProfile;
import org.ruoyi.nail.customer.mapper.NailCustomerProfileMapper;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailChannelMessage;
import org.ruoyi.nail.reception.domain.NailConversation;
import org.ruoyi.nail.reception.mapper.NailChannelMessageMapper;
import org.ruoyi.nail.reception.mapper.NailConversationMapper;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.touch.service.TouchTaskPlanner;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;

/**
 * 沉睡客户唤醒外呼闭环：扫描沉默会话候选 → 解析客户 → 创建 DORMANT_WAKEUP 触达任务。
 *
 * <p>发送由现有触达链路完成（TouchDispatchJob → 渠道网关），自带许可门槛
 * （仅 AI_ACTIVE 会话 + 活跃渠道客户）、静默时段平移、幂等去重、失败退避重试。</p>
 *
 * <p>频率窗口：同一客户在 {@code outreachFrequencyDays} 天内至多唤醒一次，
 * 由幂等 key 的窗口序号保证（{@code dormant:{customerId}:{windowIndex}}）。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReceptionOutreachJob {
    private final ReceptionProperties properties;
    private final NailChannelMessageMapper messageMapper;
    private final NailConversationMapper conversationMapper;
    private final NailCustomerProfileMapper customerMapper;
    private final TouchTaskPlanner planner;
    private final ReceptionMetrics metrics;

    @Scheduled(fixedDelayString = "${nail.reception.outreach-scan-interval-ms:1800000}",
               initialDelayString = "${nail.reception.outreach-initial-delay-ms:600000}")
    public void scanAndPush() {
        if (!properties.isOutreachEnabled() || properties.getOutreachSilenceDays() <= 0) {
            return;
        }
        Date now = new Date();
        Date silenceBefore = Date.from(Instant.now().minus(Duration.ofDays(properties.getOutreachSilenceDays())));
        String windowKey = frequencyWindowKey(silenceBefore);
        try {
            List<NailChannelMessage> candidates = messageMapper.selectSilentCandidates(silenceBefore,
                "AI_ACTIVE", properties.getOutreachScanBatchSize());
            metrics.event("outreach_candidates", "all", candidates.size());
            int planned = 0;
            for (NailChannelMessage candidate : candidates) {
                if (planWakeup(candidate, windowKey, now)) {
                    planned++;
                }
            }
            metrics.event("outreach_planned", "all", planned);
            log.info("Outreach scan completed: candidates={}, planned={}, windowKey={}",
                candidates.size(), planned, windowKey);
        } catch (RuntimeException failure) {
            log.warn("Outreach 扫描失败", failure);
            metrics.event("outreach_scan_error", "all");
        }
    }

    /**
     * 为单个候选创建唤醒任务。返回是否成功创建；单候选失败只记日志不阻断其他候选。
     */
    private boolean planWakeup(NailChannelMessage candidate, String windowKey, Date now) {
        String tenantId = candidate.getTenantId();
        Long conversationId = candidate.getConversationId();
        if (tenantId == null || tenantId.isBlank() || conversationId == null) {
            return false;
        }
        try {
            Long customerId = resolveCustomerId(tenantId, conversationId);
            if (customerId == null) {
                log.debug("Outreach skipped: no resolvable customer, conversationId={}", conversationId);
                return false;
            }
            planner.scheduleDormantWakeup(tenantId, customerId, windowKey, now);
            return true;
        } catch (RuntimeException failure) {
            log.warn("Outreach wakeup planning failed, tenantId={}, conversationId={}, type={}",
                tenantId, conversationId, failure.getClass().getSimpleName());
            return false;
        }
    }

    private Long resolveCustomerId(String tenantId, Long conversationId) {
        NailConversation conversation = conversationMapper.selectOne(
            Wrappers.<NailConversation>lambdaQuery()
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
     * 频率窗口序号：silenceBefore 落在"每 outreachFrequencyDays 天一个窗口"的序号。
     * 同一窗口内的重复扫描产出相同 key，由触达任务表幂等去重。
     */
    private String frequencyWindowKey(Date silenceBefore) {
        long epochDay = silenceBefore.toInstant().atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay();
        long windowIndex = Math.floorDiv(epochDay, Math.max(1, properties.getOutreachFrequencyDays()));
        return "dormant-w" + windowIndex;
    }
}
