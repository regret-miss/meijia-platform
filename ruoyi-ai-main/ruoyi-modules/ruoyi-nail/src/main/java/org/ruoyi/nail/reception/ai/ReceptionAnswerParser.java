package org.ruoyi.nail.reception.ai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 模型输出解析器（阶段：置信度真实化）。
 *
 * <p>模型被要求输出 {@code {"answer": "...", "confidence": 0.x}} 的 JSON。
 * 本类负责容错解析：</p>
 * <ul>
 *   <li>JSON 合法 → 提取 answer + confidence（confidence 夹到 0~1）</li>
 *   <li>JSON 不合法（模型偶尔不听话）→ 把原文当 answer，confidence 按"有无证据"给保守默认</li>
 *   <li>answer 为空 → 返回失败标记</li>
 * </ul>
 *
 * <p>解析逻辑独立成类，便于单测，也避免生成器膨胀。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReceptionAnswerParser {

    private final ObjectMapper objectMapper;

    /**
     * 解析模型原始输出。
     *
     * @param raw      模型返回的原始文本
     * @param hasEvidence 是否有 RAG 证据（用于 JSON 解析失败时的保守兜底）
     * @return 解析结果；answer 为空时返回 {@link ParsedAnswer#empty()}
     */
    public ParsedAnswer parse(String raw, boolean hasEvidence) {
        if (raw == null || raw.isBlank()) {
            return ParsedAnswer.empty();
        }
        String json = extractJson(raw.trim());
        if (json == null) {
            // 模型没输出 JSON，把原文当回答，置信度保守兜底
            return new ParsedAnswer(raw.trim(), hasEvidence ? 0.6D : 0.45D);
        }
        try {
            JsonNode node = objectMapper.readTree(json);
            JsonNode answerNode = node.get("answer");
            if (answerNode == null || answerNode.isNull() || answerNode.asText().isBlank()) {
                return ParsedAnswer.empty();
            }
            String answer = answerNode.asText().trim();
            double confidence = node.has("confidence") && node.get("confidence").isNumber()
                ? node.get("confidence").asDouble()
                : (hasEvidence ? 0.6D : 0.45D);
            if (Double.isNaN(confidence) || Double.isInfinite(confidence)) {
                confidence = hasEvidence ? 0.6D : 0.45D;
            }
            confidence = Math.max(0.0D, Math.min(1.0D, confidence));
            return new ParsedAnswer(answer, confidence);
        } catch (JsonProcessingException failure) {
            log.debug("模型输出 JSON 解析失败，降级为纯文本, raw={}", raw);
            return new ParsedAnswer(raw.trim(), hasEvidence ? 0.6D : 0.45D);
        }
    }

    /** 兼容模型偶包 markdown ```json 围栏。 */
    private static String extractJson(String raw) {
        if (raw.startsWith("{")) {
            return raw;
        }
        int fence = raw.indexOf("```");
        if (fence >= 0) {
            int bodyStart = raw.indexOf('{', fence);
            int bodyEnd = raw.lastIndexOf('}');
            if (bodyStart >= 0 && bodyEnd > bodyStart) {
                return raw.substring(bodyStart, bodyEnd + 1);
            }
        }
        // 尝试从任意位置截取 { ... }
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return raw.substring(start, end + 1);
        }
        return null;
    }

    /**
     * 解析结果。
     *
     * @param answer     给客户的回答文本
     * @param confidence 真实置信度（0~1）
     */
    public record ParsedAnswer(String answer, double confidence) {
        public static ParsedAnswer empty() {
            return new ParsedAnswer("", 0.0D);
        }
    }
}