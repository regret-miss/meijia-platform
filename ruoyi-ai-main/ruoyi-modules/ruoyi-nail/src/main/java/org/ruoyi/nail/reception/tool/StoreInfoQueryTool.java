package org.ruoyi.nail.reception.tool;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.rag.KnowledgeEvidence;
import org.ruoyi.nail.reception.rag.TenantKnowledgeRetriever;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class StoreInfoQueryTool implements ReceptionTool {
    private final TenantKnowledgeRetriever retriever;

    @Override
    public ReceptionCapability capability() {
        return ReceptionCapability.QUERY_STORE_INFO;
    }

    @Override
    public ReceptionToolResult execute(ReceptionToolRequest request) {
        List<KnowledgeEvidence> evidence = retriever.retrieveByEntryType(request.tenantId(), request.entryType());
        if (evidence == null || evidence.isEmpty()) {
            List<KnowledgeEvidence> fallback = retriever.retrieve(request.tenantId(), request.question());
            evidence = fallback == null ? List.of() : fallback.stream()
                .filter(item -> request.entryType().equalsIgnoreCase(item.entryType())).toList();
        }
        return evidence.isEmpty() ? new ReceptionToolResult("", List.of())
            : new ReceptionToolResult(evidence.get(0).content(), evidence);
    }
}
