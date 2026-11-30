package org.ruoyi.nail.reception.ai;

/**
 * 模型生成结果。
 *
 * <p>阶段 B 起，{@code confidence} 由模型真实返回（不再硬编码 0.82）；
 * token 数也真实上报。零成本的工厂方法 {@link #empty()} 用于失败/拒绝场景。</p>
 */
public record GeneratedReceptionAnswer(
    String content,
    double confidence,
    int inputTokens,
    int outputTokens
) {
    public GeneratedReceptionAnswer {
        if (Double.isNaN(confidence) || Double.isInfinite(confidence)) {
            confidence = 0.0D;
        }
        if (confidence < 0.0D) confidence = 0.0D;
        if (confidence > 1.0D) confidence = 1.0D;
        if (inputTokens < 0) inputTokens = 0;
        if (outputTokens < 0) outputTokens = 0;
    }

    /**
     * 旧接口兼容：默认 token=0（与之前一致）。
     */
    public GeneratedReceptionAnswer(String content, double confidence) {
        this(content, confidence, 0, 0);
    }

    /**
     * 失败/拒绝时的占位答案：内容空、置信度 0、token=0。
     */
    public static GeneratedReceptionAnswer empty() {
        return new GeneratedReceptionAnswer("", 0.0D, 0, 0);
    }
}