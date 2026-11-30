package org.ruoyi.nail.reception.channel.wecom;

import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/** JDK HttpClient 默认实现。 */
@Component
public class JavaNetWecomHttp implements WecomHttp {

    private final HttpClient client = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .build();

    @Override
    public String get(String url) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(20))
            .GET()
            .build();
        return exchange(request);
    }

    @Override
    public String postJson(String url, String jsonBody) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(20))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
            .build();
        return exchange(request);
    }

    private String exchange(HttpRequest request) {
        try {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw new WecomHttpException(response.statusCode(),
                    "wecom http " + response.statusCode() + ": " + summarize(response.body()));
            }
            return response.body();
        } catch (java.io.IOException | java.lang.InterruptedException failure) {
            if (failure instanceof java.lang.InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            throw new WecomHttpException(0, "wecom transport failure: " + failure.getClass().getSimpleName());
        }
    }

    private static String summarize(String body) {
        String safe = body == null ? "" : body.replaceAll("\\s+", " ").trim();
        return safe.length() <= 300 ? safe : safe.substring(0, 300);
    }
}
