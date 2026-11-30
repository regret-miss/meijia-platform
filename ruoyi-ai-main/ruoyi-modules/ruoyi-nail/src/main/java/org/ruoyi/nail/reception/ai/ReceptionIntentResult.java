package org.ruoyi.nail.reception.ai;

/**
 * 意图分类结果（模型输出）。
 *
 * @param category       意图分类
 * @param confidence     置信度（0.0~1.0），未填或解析失败时为 0.0
 * @param serviceType    服务类型槽位（如 "纯色"、"延长"），可空
 * @param timePreference 时间偏好槽位（如 "明天下午"、"周末"），可空
 * @param technician     技师偏好槽位，可空
 * @param partySize      人数，可空
 * @param reason         模型判断理由，仅作审计，不展示给客户
 */
public record ReceptionIntentResult(
    ReceptionIntentCategory category,
    double confidence,
    String serviceType,
    String timePreference,
    String technician,
    Integer partySize,
    String reason
) {
    public ReceptionIntentResult {
        if (category == null) {
            category = ReceptionIntentCategory.UNKNOWN;
        }
        if (Double.isNaN(confidence) || Double.isInfinite(confidence)) {
            confidence = 0.0D;
        }
        if (confidence < 0.0D) confidence = 0.0D;
        if (confidence > 1.0D) confidence = 1.0D;
    }

    public boolean isAccepted(double threshold) {
        return category != ReceptionIntentCategory.UNKNOWN && confidence >= threshold;
    }
}