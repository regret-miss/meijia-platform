package org.ruoyi.nail.reception.tool;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.ruoyi.nail.artisan.domain.NailArtisan;
import org.ruoyi.nail.artisan.mapper.NailArtisanMapper;
import org.ruoyi.nail.booking.domain.NailScheduleSlot;
import org.ruoyi.nail.booking.mapper.NailScheduleSlotMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class ScheduleQueryTool implements ReceptionTool {
    private static final DateTimeFormatter SLOT_FORMAT = DateTimeFormatter.ofPattern("M月d日 HH:mm");
    private final NailScheduleSlotMapper slotMapper;
    private final NailArtisanMapper artisanMapper;

    public ScheduleQueryTool(NailScheduleSlotMapper slotMapper) {
        this(slotMapper, (NailArtisanMapper) null);
    }

    @Autowired
    public ScheduleQueryTool(NailScheduleSlotMapper slotMapper, ObjectProvider<NailArtisanMapper> artisanMapperProvider) {
        this(slotMapper, artisanMapperProvider == null ? null : artisanMapperProvider.getIfAvailable());
    }

    public ScheduleQueryTool(NailScheduleSlotMapper slotMapper, NailArtisanMapper artisanMapper) {
        this.slotMapper = slotMapper;
        this.artisanMapper = artisanMapper;
    }

    @Override
    public ReceptionCapability capability() {
        return ReceptionCapability.QUERY_SCHEDULE;
    }

    @Override
    public ReceptionToolResult execute(ReceptionToolRequest request) {
        List<NailScheduleSlot> slots = slotMapper.selectList(Wrappers.<NailScheduleSlot>lambdaQuery()
            .eq(NailScheduleSlot::getTenantId, request.tenantId()).eq(NailScheduleSlot::getStatus, "OPEN")
            .eq(NailScheduleSlot::getDelFlag, "0").gt(NailScheduleSlot::getStartTime, new Date())
            .apply("booked_count < capacity").orderByAsc(NailScheduleSlot::getStartTime).last("limit 5"));
        if (slots.isEmpty()) {
            return new ReceptionToolResult("", List.of());
        }
        Map<Long, String> artisanNames = resolveArtisanNames(request.tenantId(), slots);
        StringBuilder answer = new StringBuilder("近期可预约时段：");
        slots.forEach(slot -> answer.append("\n- ").append(SLOT_FORMAT.format(
            slot.getStartTime().toInstant().atZone(ZoneId.systemDefault())))
            .append("（").append(artisanNames.getOrDefault(slot.getTechnicianId(), "门店美甲师")).append("）"));
        answer.append("\n回复您想选的日期和时间，我再帮您确认预约信息。");
        return new ReceptionToolResult(answer.toString(), List.of());
    }

    private Map<Long, String> resolveArtisanNames(String tenantId, List<NailScheduleSlot> slots) {
        Map<Long, String> names = new HashMap<>();
        if (artisanMapper == null) {
            return names;
        }
        for (NailScheduleSlot slot : slots) {
            Long techId = slot.getTechnicianId();
            if (techId == null || names.containsKey(techId)) {
                continue;
            }
            try {
                NailArtisan artisan = artisanMapper.find(tenantId, techId);
                if (artisan == null) {
                    artisan = artisanMapper.findByUser(tenantId, techId);
                }
                if (artisan != null && artisan.getDisplayName() != null && !artisan.getDisplayName().isBlank()) {
                    names.put(techId, artisan.getDisplayName().trim());
                }
            } catch (RuntimeException ignored) {
            }
        }
        return names;
    }
}
