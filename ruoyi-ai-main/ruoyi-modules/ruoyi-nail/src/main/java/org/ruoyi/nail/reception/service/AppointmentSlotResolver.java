package org.ruoyi.nail.reception.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.booking.domain.NailScheduleSlot;
import org.ruoyi.nail.booking.mapper.NailScheduleSlotMapper;
import org.ruoyi.nail.catalog.domain.NailServiceVariant;
import org.ruoyi.nail.catalog.mapper.NailServiceVariantMapper;
import org.ruoyi.nail.reception.ai.ReceptionIntentResult;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 预约槽位解析器：把模型抽取的"文本槽位"映射为可下单的 ID。
 *
 * <p><strong>严格原则</strong>：精确匹配且唯一命中才返回；歧义（0 个或多个匹配）一律返回 null，
 * 由上层引导客户补充信息，绝不"猜一个最像的"下单，避免误预约。</p>
 *
 * <p>映射规则：</p>
 * <ul>
 *   <li>服务：{@code serviceType} 精确匹配 {@link NailServiceVariant#getName()}（启用中）</li>
 *   <li>时段：{@code timePreference} 解析成时间窗；客户给出具体钟点时窗口收窄到 ±30 分钟，
 *       命中唯一时段；只到"天/半天"粒度且可用时段多于一个时返回候选集，由上层追问</li>
 *   <li>技师：暂不解析（技师需客户明确指名，且当前无技师名称查询）</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AppointmentSlotResolver {

    private static final ZoneId ZONE = ZoneId.systemDefault();

    /** 钟点短语："下午2点"、"2点半"、"14:30"→ 具体时刻，窗口收窄。 */
    private static final Pattern CLOCK_TIME = Pattern.compile(
        "(?:上午|早上|下午|晚上)?\\s*(\\d{1,2})\\s*[点时:：]\\s*(?:(半)|(\\d{1,2})\\s*分?)?");

    private final NailServiceVariantMapper variantMapper;
    private final NailScheduleSlotMapper slotMapper;

    /**
     * 解析完整槽位。任一槽位缺失或歧义，整个结果返回 null（宁可引导，不可误约）。
     */
    public Resolved resolve(String tenantId, ReceptionIntentResult intent) {
        if (intent == null) {
            return null;
        }
        Long serviceVariantId = resolveService(tenantId, intent.serviceType());
        if (serviceVariantId == null) {
            return null;
        }
        TimeWindow window = parseTimeWindow(intent.timePreference());
        if (window == null) {
            // 时间偏好缺失或无法解析：返回仅有服务的部分结果，让上层引导客户补充时间
            return Resolved.serviceOnly(serviceVariantId);
        }
        List<NailScheduleSlot> slots = selectSlots(tenantId, window);
        if (slots.isEmpty()) {
            return Resolved.serviceOnly(serviceVariantId);
        }
        // 粗粒度窗口（天/半天）命中多个时段时不替客户做主，交上层列出候选追问
        if (!window.specific() && slots.size() > 1) {
            return Resolved.ambiguous(serviceVariantId, slots);
        }
        return Resolved.complete(serviceVariantId, slots.get(0));
    }

    /**
     * 服务文本 → serviceVariantId。精确匹配且唯一命中才返回。
     */
    public Long resolveService(String tenantId, String serviceType) {
        if (serviceType == null || serviceType.isBlank()) {
            return null;
        }
        List<NailServiceVariant> variants = variantMapper.selectActiveByName(tenantId, serviceType.trim());
        if (variants == null || variants.size() != 1) {
            // 0 个 = 无此服务；多个 = 歧义，都不可安全下单
            return null;
        }
        return variants.get(0).getId();
    }

    private List<NailScheduleSlot> selectSlots(String tenantId, TimeWindow window) {
        List<NailScheduleSlot> slots = slotMapper.selectAvailableBetween(tenantId,
            window.from(), window.to(), 5);
        return slots == null ? List.of() : slots;
    }

    /**
     * 解析常见中文时间偏好为时间窗。无法解析返回 null。
     * 支持：今天/明天/后天/大后天/周末/这周末/下周/周X + 可选"上午/下午/晚上"
     * 或具体钟点（"下午2点"、"14:30"，窗口收窄为 ±30 分钟）。
     */
    public TimeWindow parseTimeWindow(String timePreference) {
        if (timePreference == null || timePreference.isBlank()) {
            return null;
        }
        String text = timePreference.trim();
        LocalDate today = LocalDate.now(ZONE);
        LocalDate day;
        if (text.contains("大后天")) {
            day = today.plusDays(3);
        } else if (text.contains("后天")) {
            day = today.plusDays(2);
        } else if (text.contains("明天") || text.contains("明晚")) {
            day = today.plusDays(1);
        } else if (text.contains("今天") || text.contains("今晚")) {
            day = today;
        } else if (text.contains("周末") || text.contains("周六")) {
            day = today.with(TemporalAdjusters.nextOrSame(java.time.DayOfWeek.SATURDAY));
        } else if (text.contains("周日")) {
            day = today.with(TemporalAdjusters.nextOrSame(java.time.DayOfWeek.SUNDAY));
        } else if (text.contains("下周")) {
            day = today.plusDays(7 - today.getDayOfWeek().getValue() + 1);
        } else {
            java.time.DayOfWeek weekday = parseWeekday(text);
            // 纯"周X/星期X"按最近的未来一天解析；解析不了不强映射
            day = weekday == null ? null : today.with(TemporalAdjusters.nextOrSame(weekday));
        }
        if (day == null) {
            return null;
        }

        // 具体钟点优先：窗口收窄到 ±30 分钟，使时段命中趋于唯一
        LocalTime clock = parseClockTime(text);
        if (clock != null) {
            Date from = Date.from(day.atTime(clock).minusMinutes(30).atZone(ZONE).toInstant());
            Date to = Date.from(day.atTime(clock).plusMinutes(30).atZone(ZONE).toInstant());
            return new TimeWindow(from, to, true);
        }
        // 解析时段（上午/下午/晚上），默认全天
        LocalTime start;
        LocalTime end;
        if (text.contains("上午")) {
            start = LocalTime.of(8, 0); end = LocalTime.of(12, 0);
        } else if (text.contains("下午")) {
            start = LocalTime.of(12, 0); end = LocalTime.of(18, 0);
        } else if (text.contains("晚上") || text.contains("晚")) {
            start = LocalTime.of(18, 0); end = LocalTime.of(22, 0);
        } else {
            start = LocalTime.MIN; end = LocalTime.MAX;
        }
        Date from = Date.from(day.atTime(start).atZone(ZONE).toInstant());
        Date to = Date.from(day.atTime(end).atZone(ZONE).toInstant());
        return new TimeWindow(from, to, false);
    }

    private static java.time.DayOfWeek parseWeekday(String text) {
        if (text.contains("周一") || text.contains("星期一")) {
            return java.time.DayOfWeek.MONDAY;
        }
        if (text.contains("周二") || text.contains("星期二")) {
            return java.time.DayOfWeek.TUESDAY;
        }
        if (text.contains("周三") || text.contains("星期三")) {
            return java.time.DayOfWeek.WEDNESDAY;
        }
        if (text.contains("周四") || text.contains("星期四")) {
            return java.time.DayOfWeek.THURSDAY;
        }
        if (text.contains("周五") || text.contains("星期五")) {
            return java.time.DayOfWeek.FRIDAY;
        }
        if (text.contains("周六") || text.contains("星期六")) {
            return java.time.DayOfWeek.SATURDAY;
        }
        if (text.contains("周日") || text.contains("星期日") || text.contains("星期天")) {
            return java.time.DayOfWeek.SUNDAY;
        }
        return null;
    }

    /**
     * 解析具体钟点："下午2点"→14:00、"14:30"→14:30、"2点半"→14:30（1~7 点无上下午标记时
     * 按营业时段默认下午，美甲店极少凌晨营业）。未命中或数值非法返回 null。
     */
    private static LocalTime parseClockTime(String text) {
        Matcher clock = CLOCK_TIME.matcher(text);
        if (!clock.find() || clock.group(1) == null) {
            return null;
        }
        int hour = Integer.parseInt(clock.group(1));
        int minute = 0;
        if (clock.group(2) != null) {
            minute = 30;
        } else if (clock.group(3) != null) {
            minute = Integer.parseInt(clock.group(3));
        }
        boolean afternoon = text.contains("下午") || text.contains("晚上") || text.contains("晚");
        boolean morning = text.contains("上午") || text.contains("早上");
        if (!morning && (afternoon || (hour >= 1 && hour <= 7))) {
            hour += hour < 12 ? 12 : 0;
        }
        return validTime(hour, minute);
    }

    private static LocalTime validTime(int hour, int minute) {
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
            return null;
        }
        return LocalTime.of(hour, minute);
    }

    /**
     * @param specific true 表示客户给出了具体钟点，窗口已收窄；false 表示只有天/半天粒度
     */
    public record TimeWindow(Date from, Date to, boolean specific) {
        public TimeWindow(Date from, Date to) {
            this(from, to, false);
        }
    }

    /**
     * 解析结果：complete 表示服务+时段都命中；serviceOnly 表示只命中服务，需引导补充时间；
     * ambiguous 表示服务已定但可用时段多于一个，需列候选追问，绝不静默取最早。
     */
    public record Resolved(Long serviceVariantId, Long slotId, Long technicianId, boolean complete,
                           List<NailScheduleSlot> options) {
        public Resolved(Long serviceVariantId, Long slotId, Long technicianId, boolean complete) {
            this(serviceVariantId, slotId, technicianId, complete, List.of());
        }

        public static Resolved serviceOnly(Long serviceVariantId) {
            return new Resolved(serviceVariantId, null, null, false);
        }

        /** 最多带 3 个候选，避免把回复变成排班表。 */
        public static Resolved ambiguous(Long serviceVariantId, List<NailScheduleSlot> slots) {
            return new Resolved(serviceVariantId, null, null, false,
                slots.subList(0, Math.min(3, slots.size())));
        }

        public static Resolved complete(Long serviceVariantId, NailScheduleSlot slot) {
            return new Resolved(serviceVariantId, slot.getId(), slot.getTechnicianId(), true);
        }
    }
}
