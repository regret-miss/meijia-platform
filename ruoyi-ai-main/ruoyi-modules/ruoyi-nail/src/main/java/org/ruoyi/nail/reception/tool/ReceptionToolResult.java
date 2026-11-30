package org.ruoyi.nail.reception.tool;

import org.ruoyi.nail.reception.rag.KnowledgeEvidence;

import java.util.List;

public record ReceptionToolResult(String content, List<KnowledgeEvidence> evidence, Long resourceId,
                                  boolean manualConfirmationRequired) {
    public ReceptionToolResult(String content, List<KnowledgeEvidence> evidence, Long resourceId) {
        this(content, evidence, resourceId, false);
    }

    public ReceptionToolResult(String content, List<KnowledgeEvidence> evidence) {
        this(content, evidence, null, false);
    }

    public ReceptionToolResult {
        content = content == null ? "" : content;
        evidence = evidence == null ? List.of() : List.copyOf(evidence);
    }

    /**
     * 工具按人工闸门主动放弃写入（开关关闭 / 必须人工确认）：调用方必须把它当成
     * "需人工处理"而非失败——resourceId 为空的正常返回与故障返回靠本标记区分。
     */
    public static ReceptionToolResult manualConfirmation(String content) {
        return new ReceptionToolResult(content, List.of(), null, true);
    }

    public boolean empty() {
        return content.isBlank() && evidence.isEmpty();
    }
}
