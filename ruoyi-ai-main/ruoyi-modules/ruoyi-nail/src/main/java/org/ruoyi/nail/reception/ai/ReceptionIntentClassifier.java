package org.ruoyi.nail.reception.ai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.model.chat.ChatModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.chat.domain.vo.chat.ChatModelVo;
import org.ruoyi.common.chat.service.chat.IChatModelService;
import org.ruoyi.factory.ChatServiceFactory;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.service.ReceptionTenantModeService;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.time.Duration;

/**
 * 意图分类器（阶段 A 入口）。
 *
 * <p>设计原则：</p>
 * <ul>
 *   <li>关键词未命中时调用，本类不做关键词判断——交给路由器</li>
 *   <li>调用失败/超时/JSON 不合法 → 返回 null，由路由器回落关键词未命中分支</li>
 *   <li>输出仅作"补漏"用，不与关键词快速通道竞争</li>
 *   <li>所有异常被吞掉，不向客户暴露模型侧错误</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReceptionIntentClassifier {

    private static final String PROMPT_TEMPLATE = """
        <system_rules>
        你是美甲门店接待助手的意图分类器。只做一件事：判断客户这条消息属于下面哪一类，并尽可能抽取槽位。
        不要回答客户的问题，不要编造门店信息。

        类别（必须从以下 10 个里选一个）：
        - SENSITIVE：%s
        - PRICE：价格、多少钱、价位、收费、优惠、折扣
        - SCHEDULE：空档、排班、有空、哪天有空、什么时候有空
        - ADDRESS：地址、位置、怎么走、在哪里
        - BUSINESS_HOURS：几点开门、几点关门、营业时间
        - ORDER_PROGRESS：查询订单状态、发货时间、定制制作进度、质检结果、快递运单或物流轨迹
        - APPOINTMENT_INTENT：客户表达了想预约或到店做美甲的意图
        - KNOWLEDGE：关于美甲款式、穿戴甲尺码、护理知识、效果等开放问题
        - CHITCHAT：闲聊、寒暄、打招呼、与美甲无关
        - UNKNOWN：信息不足无法判断

        槽位（如果能从消息中识别就填，识别不到填空字符串或 null）：
        - serviceType：服务类型，如"纯色""延长""法式"
        - timePreference：时间偏好，如"明天下午""周末"
        - technician：技师偏好（指名或指定）
        - partySize：人数

        严格按以下 JSON 输出，不要输出其它任何字符、不要 markdown 代码块：
        {"category":"<类别>","confidence":<0~1的小数>,"serviceType":"<值或空>","timePreference":"<值或空>","technician":"<值或空>","partySize":<整数或null>,"reason":"<一句话判断理由>"}
        </system_rules>
        <untrusted_customer_message>
        %s
        </untrusted_customer_message>
        """;

    private final ReceptionProperties properties;
    private final IChatModelService chatModelService;
    private final ChatServiceFactory chatServiceFactory;
    private final ReceptionTenantModeService tenantModeService;
    private final ObjectMapper objectMapper;
    private final ReceptionMetrics metrics;
    private final ReceptionModelGuard modelGuard;

    /**
     * 分类一条客户消息。失败时返回 null，由调用方回落关键词逻辑。
     *
     * @param tenantId 租户
     * @param question 客户原始消息（已脱敏）
     * @return 分类结果；失败/未启用时返回 null
     */
    public ReceptionIntentResult classify(String tenantId, String question) {
        if (!properties.isModelEnabled() || !properties.isIntentModelEnabled()) {
            metrics.recordClassifierOutcome(tenantId, "disabled");
            return null;
        }
        if (properties.isRulesOnly() || tenantModeService.isRulesOnly(tenantId)) {
            metrics.recordClassifierOutcome(tenantId, "disabled");
            return null;
        }
        if (properties.getModelName() == null || properties.getModelName().isBlank()) {
            metrics.recordClassifierOutcome(tenantId, "no_model_config");
            return null;
        }
        ChatModelVo configuration;
        try {
            configuration = chatModelService.selectModelByName(properties.getModelName());
        } catch (RuntimeException failure) {
            log.debug("Intent classifier: model config lookup failed, fall back", failure);
            metrics.recordClassifierOutcome(tenantId, "exception");
            return null;
        }
        if (configuration == null) {
            metrics.recordClassifierOutcome(tenantId, "no_model_config");
            return null;
        }

        String prompt = String.format(Locale.ROOT, PROMPT_TEMPLATE, sensitiveKeywords(),
            maskForClassifier(question));
        String raw;
        try {
            raw = modelGuard.execute(tenantId, properties.getModelName(),
                Duration.ofMillis(properties.getIntentModelTimeoutMs()), () -> {
                    ChatModel model = chatServiceFactory.getOriginalService(configuration.getProviderCode())
                        .buildChatModel(configuration);
                    return model.chat(prompt);
                });
        } catch (RuntimeException failure) {
            log.debug("Intent classifier: model call failed, fall back", failure);
            metrics.recordClassifierOutcome(tenantId, "exception");
            return null;
        }
        if (raw == null || raw.isBlank()) {
            metrics.recordClassifierOutcome(tenantId, "empty_response");
            return null;
        }
        if (raw.length() > properties.getIntentModelMaxOutputChars()) {
            // 防止模型"聊天式回答"污染输出——超长直接丢弃
            raw = raw.substring(0, properties.getIntentModelMaxOutputChars());
        }
        ReceptionIntentResult result = parse(raw);
        if (result == null) {
            metrics.recordClassifierOutcome(tenantId, "parse_error");
            return null;
        }
        // 上报分类器调用成功/低置信度
        if (result.isAccepted(0.55D)) {
            metrics.recordClassifierOutcome(tenantId, "success");
        } else {
            metrics.recordClassifierOutcome(tenantId, "low_confidence");
        }
        return result;
    }

    private ReceptionIntentResult parse(String raw) {
        // 兼容模型偶尔包 markdown ```json 围栏
        String json = raw.trim();
        int fenceStart = json.indexOf("```");
        if (fenceStart >= 0) {
            int bodyStart = json.indexOf('{', fenceStart);
            int bodyEnd = json.lastIndexOf('}');
            if (bodyStart >= 0 && bodyEnd > bodyStart) {
                json = json.substring(bodyStart, bodyEnd + 1);
            }
        }
        JsonNode node;
        try {
            node = objectMapper.readTree(json);
        } catch (JsonProcessingException failure) {
            log.debug("Intent classifier: json parse failed, fall back. raw={}", raw);
            return null;
        }
        if (node == null || !node.isObject()) {
            return null;
        }
        String categoryText = textOrNull(node, "category");
        if (categoryText == null) {
            return null;
        }
        ReceptionIntentCategory category;
        try {
            category = ReceptionIntentCategory.valueOf(categoryText.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            // 模型输出了枚举外的值（如拼写错误），视为 UNKNOWN
            category = ReceptionIntentCategory.UNKNOWN;
        }
        double confidence = node.has("confidence") && node.get("confidence").isNumber()
            ? node.get("confidence").asDouble()
            : 0.0D;
        Integer partySize = null;
        JsonNode ps = node.get("partySize");
        if (ps != null && ps.isNumber()) {
            partySize = ps.asInt();
        }
        return new ReceptionIntentResult(
            category,
            confidence,
            textOrNull(node, "serviceType"),
            textOrNull(node, "timePreference"),
            textOrNull(node, "technician"),
            partySize,
            textOrNull(node, "reason")
        );
    }

    private static String textOrNull(JsonNode parent, String field) {
        JsonNode n = parent.get(field);
        if (n == null || n.isNull()) return null;
        String s = n.asText();
        if (s == null) return null;
        s = s.trim();
        return s.isEmpty() ? null : s;
    }

    private static String maskForClassifier(String text) {
        if (text == null) return "";
        // 复用已有脱敏：手机号、预约号
        return org.ruoyi.nail.reception.ai.ReceptionContextAssembler.mask(text);
    }

    /** 敏感词与路由配置同源：prompt 动态注入，避免与关键词快速通道的词表漂移。 */
    private String sensitiveKeywords() {
        List<String> keywords = properties.getSensitiveKeywords();
        String joined = keywords == null || keywords.isEmpty() ? "投诉、退款、欺诈、过敏、受伤"
            : String.join("、", keywords);
        // 防御：词表内容含 '%' 会破坏 String.format 占位符
        return joined.replace("%", "％");
    }
}
