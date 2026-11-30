package org.ruoyi.nail.reception.rag;

public record KnowledgeEvidence(Long entryId, int version, String title, String content,
                                String entryType, double score) {
}

