package org.ruoyi.nail.reception.ai;

import org.ruoyi.nail.reception.rag.KnowledgeEvidence;

import java.util.List;

public interface ReceptionAnswerGenerator {
    /** 兼容旧调用（无 conversationId） */
    GeneratedReceptionAnswer generate(String tenantId, String question, List<KnowledgeEvidence> evidence);

    /** 阶段 B 新增：传入 conversationId 用于加载多轮上下文 */
    GeneratedReceptionAnswer generate(String tenantId, String question,
                                       List<KnowledgeEvidence> evidence, Long conversationId);
}