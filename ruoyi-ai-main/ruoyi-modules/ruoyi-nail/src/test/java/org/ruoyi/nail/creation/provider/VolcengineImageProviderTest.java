package org.ruoyi.nail.creation.provider;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.creation.config.CreationProperties;

import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class VolcengineImageProviderTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final byte[] ONE_PIXEL_PNG = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");

    @Test
    void successDecodesBase64PayloadWithImageDimensions() {
        ObjectNode data = MAPPER.createObjectNode().put("b64_json",
            Base64.getEncoder().encodeToString(ONE_PIXEL_PNG));
        ObjectNode body = MAPPER.createObjectNode().set("data", MAPPER.createArrayNode().add(data));
        AtomicReference<String> requestBody = new AtomicReference<>();
        GenerationHttp http = new GenerationHttp() {
            @Override
            public String postJson(String url, Map<String, String> headers, String jsonBody) {
                requestBody.set(jsonBody);
                assertTrue(headers.get("Authorization").startsWith("Bearer "));
                return body.toString();
            }

            @Override
            public byte[] download(String url) {
                return ONE_PIXEL_PNG;
            }
        };

        GeneratedImage image = new VolcengineImageProvider(properties(), http).generate(command("seedream-5-0-lite"));

        assertArrayEquals(ONE_PIXEL_PNG, image.bytes());
        assertEquals("image/png", image.mimeType());
        assertEquals(1, image.width());
        assertEquals(1, image.height());
        assertTrue(requestBody.get().contains("\"size\":\"2048x2048\""));
        assertTrue(requestBody.get().contains("\"watermark\":false"));
        assertTrue(requestBody.get().contains("\"model\":\"seedream-5-0-lite\""));
    }

    @Test
    void referenceDataUrisAreSerializedAsImageArray() {
        ObjectNode data = MAPPER.createObjectNode().put("b64_json",
            Base64.getEncoder().encodeToString(ONE_PIXEL_PNG));
        ObjectNode body = MAPPER.createObjectNode().set("data", MAPPER.createArrayNode().add(data));
        AtomicReference<String> requestBody = new AtomicReference<>();
        GenerationHttp http = new GenerationHttp() {
            @Override
            public String postJson(String url, Map<String, String> headers, String jsonBody) {
                requestBody.set(jsonBody);
                return body.toString();
            }

            @Override
            public byte[] download(String url) {
                return ONE_PIXEL_PNG;
            }
        };
        String refUri = "data:image/png;base64," + Base64.getEncoder().encodeToString(ONE_PIXEL_PNG);
        GenerationCommand cmd = new GenerationCommand(1L, "tenant-a", "compiled prompt", "seedream-5-0-pro",
            "3:4", "2K", 7L, 0, GenerationModelCall.DIRECT, List.of(refUri));

        new VolcengineImageProvider(properties(), http).generate(cmd);

        assertTrue(requestBody.get().contains("\"size\":\"1728x2304\""));
        assertTrue(requestBody.get().contains("\"image\":[\"" + refUri + "\"]"));
    }

    @Test
    void urlPayloadIsDownloadedThroughTheSameTransport() {
        ObjectNode data = MAPPER.createObjectNode().put("url", "https://model.example.com/tmp/img.png");
        ObjectNode body = MAPPER.createObjectNode().set("data", MAPPER.createArrayNode().add(data));
        GenerationHttp http = new GenerationHttp() {
            @Override
            public String postJson(String url, Map<String, String> headers, String jsonBody) {
                return body.toString();
            }

            @Override
            public byte[] download(String url) {
                return ONE_PIXEL_PNG;
            }
        };
        GeneratedImage image = new VolcengineImageProvider(properties(), http)
            .generate(command("seedream-5-0-pro"));
        assertArrayEquals(ONE_PIXEL_PNG, image.bytes());
    }

    @Test
    void primaryModelFailureFallsBackToConfiguredCandidate() {
        ObjectNode data = MAPPER.createObjectNode().put("b64_json",
            Base64.getEncoder().encodeToString(ONE_PIXEL_PNG));
        ObjectNode body = MAPPER.createObjectNode().set("data", MAPPER.createArrayNode().add(data));
        AtomicReference<Integer> calls = new AtomicReference<>(0);
        GenerationHttp http = new GenerationHttp() {
            @Override
            public String postJson(String url, Map<String, String> headers, String jsonBody) {
                int call = calls.updateAndGet(value -> value + 1);
                if (call == 1) {
                    throw new GenerationHttp.GenerationHttpException(429, "{\"error\":{\"code\":\"RateLimit\","
                        + "\"message\":\"qpm limit\"}}");
                }
                return body.toString();
            }

            @Override
            public byte[] download(String url) {
                return ONE_PIXEL_PNG;
            }
        };
        GeneratedImage image = new VolcengineImageProvider(properties(), http).generate(command(null));
        assertArrayEquals(ONE_PIXEL_PNG, image.bytes());
        assertEquals(2, calls.get());
    }

    @Test
    void exhaustedCandidatesSurfacesTheLastError() {
        GenerationHttp http = new GenerationHttp() {
            @Override
            public String postJson(String url, Map<String, String> headers, String jsonBody) {
                throw new GenerationHttp.GenerationHttpException(400, "{\"error\":{\"code\":\"InvalidParameter\","
                    + "\"message\":\"bad size\"}}");
            }

            @Override
            public byte[] download(String url) {
                throw new UnsupportedOperationException();
            }
        };
        ProviderUnavailableException failure = assertThrows(ProviderUnavailableException.class,
            () -> new VolcengineImageProvider(properties(), http).generate(command(null)));
        assertTrue(failure.getMessage().contains("InvalidParameter"));
    }

    @Test
    void missingApiKeyFailsFastWithoutTouchingTheTransport() {
        GenerationHttp http = stubHttp(() -> {
            throw new IllegalStateException("must not be called");
        }, null);
        CreationProperties properties = properties();
        properties.getVolcengine().setApiKey("");
        ProviderUnavailableException failure = assertThrows(ProviderUnavailableException.class,
            () -> new VolcengineImageProvider(properties, http).generate(command(null)));
        assertTrue(failure.getMessage().contains("api key"));
    }

    @Test
    void seedream55TransparentCutoutOmitsSeedAndRequestsPngRgba() {
        ObjectNode data = MAPPER.createObjectNode().put("b64_json",
            Base64.getEncoder().encodeToString(ONE_PIXEL_PNG));
        ObjectNode body = MAPPER.createObjectNode().set("data", MAPPER.createArrayNode().add(data));
        AtomicReference<String> requestBody = new AtomicReference<>();
        GenerationHttp http = stubHttp(() -> body.toString(), ONE_PIXEL_PNG);
        GenerationHttp capturingHttp = new GenerationHttp() {
            @Override
            public String postJson(String url, Map<String, String> headers, String jsonBody) {
                requestBody.set(jsonBody);
                return http.postJson(url, headers, jsonBody);
            }

            @Override
            public byte[] download(String url) {
                return ONE_PIXEL_PNG;
            }
        };
        CreationProperties props = properties();
        props.getVolcengine().setModel("doubao-seedream-5-5-261028");
        props.getVolcengine().setLayerModel("doubao-seedream-5-5-261028");
        GenerationCommand cmd = new GenerationCommand(1L, "tenant-a", "transparent 10 nails",
            "doubao-seedream-5-5-261028", "1:1", "2K", 7L, 0, GenerationModelCall.DIRECT,
            List.of(), "transparent", "png");

        GeneratedImage image = new VolcengineImageProvider(props, capturingHttp).generate(cmd);
        assertEquals("image/png", image.mimeType());
        assertTrue(requestBody.get().contains("\"background\":\"transparent\""));
        assertTrue(requestBody.get().contains("\"output_format\":\"png\""));
        assertTrue(!requestBody.get().contains("\"seed\""));
    }

    @Test
    void seedream55DecomposeLayersParsesLayersAndMetadata() {
        String responseJson = """
            {
              "model": "doubao-seedream-5-5-261028",
              "data": [
                {"url": "https://tos.example/base.png", "z_index": 0, "background": "opaque"},
                {
                  "url": "https://tos.example/nail1.png",
                  "z_index": 1,
                  "name": "左上焦糖琥珀美甲片",
                  "description": "玳瑁晕染配细金箔",
                  "background": "transparent",
                  "bounding_box": {"absolute": [10, 20, 300, 400], "normalized": [5, 10, 150, 200]}
                }
              ]
            }
            """;
        AtomicReference<String> requestBody = new AtomicReference<>();
        GenerationHttp http = new GenerationHttp() {
            @Override
            public String postJson(String url, Map<String, String> headers, String jsonBody) {
                requestBody.set(jsonBody);
                return responseJson;
            }

            @Override
            public byte[] download(String url) {
                return ONE_PIXEL_PNG;
            }
        };
        CreationProperties props = properties();
        props.getVolcengine().setLayerModel("doubao-seedream-5-5-261028");
        var res = new VolcengineImageProvider(props, http).decomposeLayers(
            new VolcengineImageProvider.LayerDecomposeRequest("data:image/png;base64,AA==", "", 12, false));

        assertEquals("doubao-seedream-5-5-261028", res.modelUsed());
        assertEquals(2, res.layers().size());
        assertEquals("左上焦糖琥珀美甲片", res.layers().get(1).name());
        assertEquals(List.of(10, 20, 300, 400), res.layers().get(1).bboxAbsolute());
        assertTrue(requestBody.get().contains("\"layer_decomposition\":true"));
        assertTrue(requestBody.get().contains("\"max_images\":12"));
        assertTrue(!requestBody.get().contains("\"background\""));
    }

    private static GenerationHttp stubHttp(Supplier<String> postBody, byte[] download) {
        return new GenerationHttp() {
            @Override
            public String postJson(String url, Map<String, String> headers, String jsonBody) {
                return postBody.get();
            }

            @Override
            public byte[] download(String url) {
                return download == null ? ONE_PIXEL_PNG : download;
            }
        };
    }

    private CreationProperties properties() {
        CreationProperties properties = new CreationProperties();
        properties.getVolcengine().setApiKey("test-key");
        properties.getVolcengine().setModel("seedream-5-0-lite");
        properties.getVolcengine().setFallbackModels(List.of("seedream-5-0-pro"));
        return properties;
    }

    private GenerationCommand command(String modelCode) {
        return new GenerationCommand(1L, "tenant-a", "compiled prompt", modelCode, "1:1", "2K", 7L, 0);
    }
}
