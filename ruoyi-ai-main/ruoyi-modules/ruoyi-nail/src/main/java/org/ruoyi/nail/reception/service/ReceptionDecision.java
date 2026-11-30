package org.ruoyi.nail.reception.service;

import java.util.List;
import org.ruoyi.nail.reception.rag.KnowledgeEvidence;

public record ReceptionDecision(String intent, String reply, double confidence, boolean handoff,
                                String handoffTrigger, String handoffReason, List<String> tools,
                                List<KnowledgeEvidence> evidence) {
    public static ReceptionDecision reply(String intent, String reply, List<String> tools) {
        return reply(intent, reply, tools, List.of());
    }

    public static ReceptionDecision reply(String intent, String reply, List<String> tools,
                                          List<KnowledgeEvidence> evidence) {
        return new ReceptionDecision(intent, reply, 1D, false, "", "", tools, evidence);
    }

    public static ReceptionDecision handoff(String intent, String reply, String trigger,
                                             String reason, List<String> tools) {
        return handoff(intent, reply, trigger, reason, tools, List.of());
    }

    public static ReceptionDecision handoff(String intent, String reply, String trigger,
                                             String reason, List<String> tools,
                                             List<KnowledgeEvidence> evidence) {
        return new ReceptionDecision(intent, reply, 0D, true, trigger, reason, tools, evidence);
    }
}
