package org.ruoyi.nail.reception.tool;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.ruoyi.nail.customer.domain.NailChannelUser;
import org.ruoyi.nail.customer.mapper.NailChannelUserMapper;
import org.ruoyi.nail.handprofile.HandProfileMapper;
import org.ruoyi.nail.handprofile.HandProfileRows;
import org.ruoyi.nail.handprofile.HandProfileTypes;
import org.ruoyi.nail.reception.domain.NailConversation;
import org.ruoyi.nail.reception.mapper.NailConversationMapper;
import org.ruoyi.nail.reception.rag.KnowledgeEvidence;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 消费者手部测量档案与穿戴甲尺码（XS/S/M/L + 十指宽度）推荐工具。
 */
@Component
public class HandProfileQueryTool implements ReceptionTool {

    private static final Map<String, String> STATUS_LABELS = Map.of(
        "DRAFT", "测量草稿（待提交审核）",
        "SUBMITTED", "已提交（等待美甲师校准）",
        "AWAITING_CONFIRMATION", "已校准（待您确认生效）",
        "CONFIRMED", "已确认生效"
    );

    private final HandProfileMapper handProfileMapper;
    private final NailConversationMapper conversationMapper;
    private final NailChannelUserMapper channelUserMapper;

    @Autowired
    public HandProfileQueryTool(ObjectProvider<HandProfileMapper> handProfileMapperProvider,
                                NailConversationMapper conversationMapper,
                                NailChannelUserMapper channelUserMapper) {
        this(handProfileMapperProvider == null ? null : handProfileMapperProvider.getIfAvailable(),
            conversationMapper, channelUserMapper);
    }

    public HandProfileQueryTool(HandProfileMapper handProfileMapper,
                                NailConversationMapper conversationMapper,
                                NailChannelUserMapper channelUserMapper) {
        this.handProfileMapper = handProfileMapper;
        this.conversationMapper = conversationMapper;
        this.channelUserMapper = channelUserMapper;
    }

    @Override
    public ReceptionCapability capability() {
        return ReceptionCapability.QUERY_HAND_PROFILE;
    }

    @Override
    public ReceptionToolResult execute(ReceptionToolRequest request) {
        String tenantId = request.tenantId();
        Long consumerId = resolveConsumerId(tenantId, request.customerId());

        if (consumerId != null && handProfileMapper != null) {
            try {
                HandProfileRows.Profile profile = handProfileMapper.current(tenantId, consumerId);
                if (profile != null && profile.getMeasurementId() != null) {
                    List<HandProfileTypes.Size> sizes = handProfileMapper.sizes(profile.getMeasurementId());
                    if (sizes != null && !sizes.isEmpty()) {
                        return buildMeasuredResult(profile, sizes);
                    }
                }
            } catch (RuntimeException ignored) {
                // 回落至标准尺码引导，不中断接待体验
            }
        }

        String guide = """
            穿戴甲标准尺码参考（大拇指 / 食指 / 中指 / 无名指 / 小指 宽度）：
            • XS 码：14 / 10 / 11 / 10 / 7 mm（纤细甲床）
            • S 码：15 / 11 / 12 / 11 / 8 mm（偏小常规甲床）
            • M 码：16 / 12 / 13 / 12 / 9 mm（亚洲女生标准甲床）
            • L 码：17 / 13 / 14 / 13 / 10 mm（偏宽大气甲床）

            您暂未完成专属十指手寸建档，点击下方卡片即可 1 分钟完成测量建档，下单时将自动按您的甲床毫米数一对一手工定制。""".trim();

        KnowledgeEvidence card = new KnowledgeEvidence(
            -10L, 1, "1分钟建立专属手寸档案",
            "{\"measured\":false,\"recommendedSize\":\"待测量\",\"statusLabel\":\"未建档\",\"actionText\":\"去测量手寸\"}",
            "CARD_HAND_PROFILE", 1.0D
        );
        return new ReceptionToolResult(guide, List.of(card));
    }

    private ReceptionToolResult buildMeasuredResult(HandProfileRows.Profile profile,
                                                    List<HandProfileTypes.Size> sizes) {
        Map<HandProfileTypes.Finger, BigDecimal> widths = new EnumMap<>(HandProfileTypes.Finger.class);
        for (HandProfileTypes.Size s : sizes) {
            if (s != null && s.finger() != null && s.widthMm() != null) {
                widths.put(s.finger(), s.widthMm());
            }
        }
        String leftLine = formatHandWidths(widths, true);
        String rightLine = formatHandWidths(widths, false);
        String recommended = recommendSize(widths);
        String statusLabel = STATUS_LABELS.getOrDefault(profile.getStatus(), "已建档");

        StringBuilder sb = new StringBuilder();
        sb.append("已为您调取专属手部测量档案（").append(statusLabel).append("）：\n");
        sb.append("• 推荐尺码：").append(recommended).append("\n");
        if (!leftLine.isEmpty()) {
            sb.append("• 左手宽度：").append(leftLine).append(" mm\n");
        }
        if (!rightLine.isEmpty()) {
            sb.append("• 右手宽度：").append(rightLine).append(" mm\n");
        }
        sb.append("下单时系统将自动同步此手寸档案给非遗美甲师一对一精制；如需微调甲型或更新测量数据，可点击下方档案卡进入修改。");

        String cardJson = "{\"measured\":true,\"recommendedSize\":\"" + escape(recommended)
            + "\",\"statusLabel\":\"" + escape(statusLabel)
            + "\",\"summary\":\"" + escape(leftLine.isEmpty() ? rightLine : ("左手 " + leftLine + "mm"))
            + "\",\"actionText\":\"查看手寸档案\"}";
        KnowledgeEvidence card = new KnowledgeEvidence(
            profile.getId() == null ? -11L : profile.getId(), 1,
            "专属手寸档案 · " + recommended, cardJson, "CARD_HAND_PROFILE", 1.0D
        );
        return new ReceptionToolResult(sb.toString().trim(), List.of(card));
    }

    private static String formatHandWidths(Map<HandProfileTypes.Finger, BigDecimal> widths, boolean left) {
        HandProfileTypes.Finger[] order = left
            ? new HandProfileTypes.Finger[]{
                HandProfileTypes.Finger.LEFT_THUMB, HandProfileTypes.Finger.LEFT_INDEX,
                HandProfileTypes.Finger.LEFT_MIDDLE, HandProfileTypes.Finger.LEFT_RING,
                HandProfileTypes.Finger.LEFT_LITTLE}
            : new HandProfileTypes.Finger[]{
                HandProfileTypes.Finger.RIGHT_THUMB, HandProfileTypes.Finger.RIGHT_INDEX,
                HandProfileTypes.Finger.RIGHT_MIDDLE, HandProfileTypes.Finger.RIGHT_RING,
                HandProfileTypes.Finger.RIGHT_LITTLE};
        StringBuilder sb = new StringBuilder();
        for (HandProfileTypes.Finger f : order) {
            BigDecimal w = widths.get(f);
            if (w != null) {
                if (sb.length() > 0) sb.append("/");
                sb.append(w.stripTrailingZeros().toPlainString());
            }
        }
        return sb.toString();
    }

    private static String recommendSize(Map<HandProfileTypes.Finger, BigDecimal> widths) {
        BigDecimal thumb = widths.getOrDefault(HandProfileTypes.Finger.LEFT_THUMB,
            widths.get(HandProfileTypes.Finger.RIGHT_THUMB));
        BigDecimal middle = widths.getOrDefault(HandProfileTypes.Finger.LEFT_MIDDLE,
            widths.get(HandProfileTypes.Finger.RIGHT_MIDDLE));
        if (thumb == null && middle == null) {
            return "M 码（常规标准）";
        }
        double t = thumb == null ? 16.0D : thumb.doubleValue();
        double m = middle == null ? 13.0D : middle.doubleValue();
        if (t <= 14.4D && m <= 11.4D) return "XS 码";
        if (t <= 15.4D && m <= 12.4D) return "S 码";
        if (t <= 16.4D && m <= 13.4D) return "M 码";
        if (t <= 17.5D && m <= 14.5D) return "L 码";
        return "一对一专属定制码";
    }

    private Long resolveConsumerId(String tenantId, Long conversationOrCustomerId) {
        Long convId = conversationOrCustomerId != null
            ? conversationOrCustomerId
            : ReceptionTenantContext.currentConversationId();
        if (convId == null || tenantId == null || conversationMapper == null || channelUserMapper == null) {
            return null;
        }
        try {
            NailConversation conv = conversationMapper.selectOne(Wrappers.<NailConversation>lambdaQuery()
                .eq(NailConversation::getTenantId, tenantId)
                .eq(NailConversation::getId, convId)
                .last("limit 1"), false);
            if (conv == null || conv.getChannelUserId() == null) {
                return null;
            }
            NailChannelUser user = channelUserMapper.selectOne(Wrappers.<NailChannelUser>lambdaQuery()
                .eq(NailChannelUser::getTenantId, tenantId)
                .eq(NailChannelUser::getId, conv.getChannelUserId())
                .last("limit 1"), false);
            if (user == null || user.getExternalUserId() == null) {
                return null;
            }
            String ext = user.getExternalUserId().trim();
            if (ext.startsWith("consumer:")) {
                return Long.parseLong(ext.substring("consumer:".length()).trim());
            }
            return null;
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    private static String escape(String value) {
        return (value == null ? "" : value).replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
