package org.ruoyi.nail.reception.tool;

import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.service.AiServices;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.reception.policy.ReceptionPolicyEngine;
import org.ruoyi.nail.reception.service.HandoffTaskService;

import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;

/**
 * AiServices 真实装配测试：工具发现发生在 build/chat 期（@Tool 扫描的是具体类方法），
 * 纯 mock 单测抓不住"注解写在接口上导致 0 工具"的接线错误，必须真构建一次。
 */
@Tag("dev")
class ReceptionToolAdapterWiringTest {

    @Test
    void aiServicesDiscoversAllSixToolsFromConcreteAdapter() {
        ReceptionToolAdapter adapter = new ReceptionToolAdapter(
            mock(org.ruoyi.nail.reception.tool.ReceptionToolRegistry.class),
            mock(HandoffTaskService.class),
            mock(ReceptionPolicyEngine.class));

        AtomicReference<ChatRequest> captured = new AtomicReference<>();
        ChatModel capturingModel = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                captured.set(request);
                return ChatResponse.builder().aiMessage(AiMessage.from("ok")).build();
            }
        };

        ReceptionToolAgent agent = AiServices.builder(ReceptionToolAgent.class)
            .chatModel(capturingModel)
            .tools(adapter)
            .maxToolCallingRoundTrips(1)
            .build();
        assertNotNull(agent);

        String reply = agent.chat("你好", "上下文");
        assertEquals("ok", reply);

        Set<String> toolNames = captured.get().toolSpecifications().stream()
            .map(ToolSpecification::name)
            .collect(Collectors.toSet());
        assertEquals(Set.of("queryPrice", "querySchedule", "queryStoreInfo",
            "searchKnowledge", "queryOrderProgress", "queryHandProfile",
            "createHandoffTask", "requestClarification"), toolNames);
    }
}
