package org.ruoyi.nail.creation.provider;

import org.ruoyi.nail.creation.config.CreationProperties;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/**
 * 基于 JDK HttpClient 的默认实现。超时来自 nail.creation.volcengine 配置：
 * 图片生成是分钟级调用，连接失败必须快速暴露给任务重试机制。
 */
@Component
public class JavaNetGenerationHttp implements GenerationHttp {

    private final HttpClient client;
    private final Duration requestTimeout;

    public JavaNetGenerationHttp(CreationProperties properties) {
        CreationProperties.Volcengine config = properties.getVolcengine();
        this.client = HttpClient.newBuilder()
            .connectTimeout(config.getConnectTimeout())
            .build();
        this.requestTimeout = config.getRequestTimeout();
    }

    @Override
    public String postJson(String url, Map<String, String> headers, String jsonBody) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
            .timeout(requestTimeout)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(jsonBody));
        headers.forEach(builder::header);
        try {
            HttpResponse<String> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw new GenerationHttpException(response.statusCode(), summarize(response.body()));
            }
            return response.body();
        } catch (java.io.IOException | java.lang.InterruptedException failure) {
            if (failure instanceof java.lang.InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            throw new GenerationHttpException(0, "image generation transport failure: "
                + failure.getClass().getSimpleName());
        }
    }

    @Override
    public byte[] download(String url) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
            .timeout(requestTimeout)
            .GET()
            .build();
        try {
            HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() / 100 != 2) {
                throw new GenerationHttpException(response.statusCode(),
                    "download model result failed, HTTP " + response.statusCode());
            }
            return response.body();
        } catch (java.io.IOException | java.lang.InterruptedException failure) {
            if (failure instanceof java.lang.InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            throw new GenerationHttpException(0, "download transport failure: "
                + failure.getClass().getSimpleName());
        }
    }

    private static String summarize(String body) {
        String safe = body == null ? "" : body.replaceAll("\\s+", " ").trim();
        return safe.length() <= 500 ? safe : safe.substring(0, 500);
    }
}
