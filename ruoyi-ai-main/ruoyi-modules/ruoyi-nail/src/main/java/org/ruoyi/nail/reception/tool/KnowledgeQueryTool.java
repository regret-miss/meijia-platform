package org.ruoyi.nail.reception.tool;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.rag.KnowledgeEvidence;
import org.ruoyi.nail.reception.rag.TenantKnowledgeRetriever;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class KnowledgeQueryTool implements ReceptionTool {
    private final TenantKnowledgeRetriever retriever;

    @Override
    public ReceptionCapability capability() {
        return ReceptionCapability.QUERY_KNOWLEDGE;
    }

    @Override
    public ReceptionToolResult execute(ReceptionToolRequest request) {
        return new ReceptionToolResult("", retriever.retrieve(request.tenantId(), request.question()));
    }
}
