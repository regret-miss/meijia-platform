package org.ruoyi.nail.social.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.creation.config.CreationProperties;
import org.ruoyi.nail.creation.provider.GenerationHttp;
import org.ruoyi.nail.creation.service.CreationPromptCompiler;
import org.ruoyi.nail.social.mapper.ConsumerSocialMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@Tag("dev")
class ConsumerAiArtworkControllerTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final byte[] ONE_PIXEL_PNG = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");

    @Test
    void generateUsesThreeByFourXiaohongshuPromptAndForwardsUploadedReference(@TempDir Path uploadDir) throws Exception {
        Files.write(uploadDir.resolve("ref-nail.png"), ONE_PIXEL_PNG);

        ConsumerSocialMapper mapper = Mockito.mock(ConsumerSocialMapper.class);
        when(mapper.countTodayAiArtworks(anyString(), anyLong())).thenReturn(0);
        when(mapper.findDisplayName(anyLong())).thenReturn("测试体验官");
        when(mapper.insertAiArtwork(any())).thenReturn(1);

        CreationProperties properties = new CreationProperties();
        properties.setPromptProfile("seedream-5-pro");
        properties.getVolcengine().setApiKey("test-key");
        properties.getVolcengine().setModel("ep-test-seedream-5");

        ObjectNode data = MAPPER.createObjectNode().put("b64_json", Base64.getEncoder().encodeToString(ONE_PIXEL_PNG));
        ObjectNode resp = MAPPER.createObjectNode().set("data", MAPPER.createArrayNode().add(data));
        AtomicReference<String> sentBody = new AtomicReference<>();
        GenerationHttp http = new GenerationHttp() {
            @Override
            public String postJson(String url, Map<String, String> headers, String jsonBody) {
                sentBody.set(jsonBody);
                return resp.toString();
            }

            @Override
            public byte[] download(String url) {
                return ONE_PIXEL_PNG;
            }
        };

        ConsumerAiArtworkController controller = new ConsumerAiArtworkController(
            mapper, properties, http, new CreationPromptCompiler(properties), MAPPER,
            uploadDir.toString(), 10, 0);

        R<ConsumerAiArtworkController.ArtworkView> result = controller.generate(
            new ConsumerPrincipal(1001L, "000000", "wechat-mini"),
            new ConsumerAiArtworkController.GenerateRequest(
                "青提玻璃珠猫眼", "/open/nail/media/ref-nail.png", "杏仁甲 · 16mm",
                "ON_HAND", null, "丝绒猫眼", "韩系清透", "黄一白", "KEEP_PALETTE"));

        assertEquals(200, result.getCode());
        assertTrue(result.getData().resultImageUrl().startsWith("/open/nail/media/ai-"));
        assertTrue(sentBody.get().contains("\"size\":\"1728x2304\""));
        assertTrue(sentBody.get().contains("\"image\":[\"data:image/png;base64,"));
        assertTrue(sentBody.get().contains("Candid Xiaohongshu beauty close-up photo"));
        assertTrue(sentBody.get().contains("fair warm ivory skin"));
        assertFalse(sentBody.get().contains("studio backdrop"));
    }

    @Test
    void designBoardModeUsesSquareTwoKAndBoardPromptWithoutFingertips(@TempDir Path uploadDir) {
        ConsumerSocialMapper mapper = Mockito.mock(ConsumerSocialMapper.class);
        when(mapper.countTodayAiArtworks(anyString(), anyLong())).thenReturn(0);
        when(mapper.findDisplayName(anyLong())).thenReturn("测试体验官");
        when(mapper.insertAiArtwork(any())).thenReturn(1);

        CreationProperties properties = new CreationProperties();
        properties.setPromptProfile("seedream-5-pro");
        properties.getVolcengine().setApiKey("test-key");
        properties.getVolcengine().setModel("ep-test-seedream-5");

        ObjectNode data = MAPPER.createObjectNode().put("b64_json", Base64.getEncoder().encodeToString(ONE_PIXEL_PNG));
        ObjectNode resp = MAPPER.createObjectNode().set("data", MAPPER.createArrayNode().add(data));
        AtomicReference<String> sentBody = new AtomicReference<>();
        GenerationHttp http = new GenerationHttp() {
            @Override
            public String postJson(String url, Map<String, String> headers, String jsonBody) {
                sentBody.set(jsonBody);
                return resp.toString();
            }

            @Override
            public byte[] download(String url) {
                return ONE_PIXEL_PNG;
            }
        };

        ConsumerAiArtworkController controller = new ConsumerAiArtworkController(
            mapper, properties, http, new CreationPromptCompiler(properties), MAPPER,
            uploadDir.toString(), 10, 0);

        R<ConsumerAiArtworkController.ArtworkView> result = controller.generate(
            new ConsumerPrincipal(1002L, "000000", "wechat-mini"),
            new ConsumerAiArtworkController.GenerateRequest(
                "湘绣缠枝莲", "", "短方圆 · 13mm",
                "DESIGN_BOARD", null, "立体雕花", null, null, null));

        assertEquals(200, result.getCode());
        assertTrue(sentBody.get().contains("\"size\":\"2048x2048\""));
        assertTrue(sentBody.get().contains("Boutique nail atelier design board"));
        assertFalse(sentBody.get().contains("female fingertips"));
    }
}
