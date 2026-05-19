package com.wjs.rag.infrastructure.openai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.util.function.Consumer;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * OpenAI 兼容网关的极简 HTTP POST（JSON）：使用 JDK {@link HttpClient}，避免额外依赖。
 */
public final class OpenAiHttpUtil {

    private OpenAiHttpUtil() {}

    /**
     * 向指定完整 URL 发送 JSON POST，并携带 Bearer 鉴权。
     *
     * @param fullUrl 完整地址（例如 https://api.openai.com/v1/chat/completions）
     * @param apiKey Bearer Token，不可为空
     * @param jsonBody 请求体 JSON 字符串
     * @param connectTimeoutMs 连接超时（毫秒）
     * @param readTimeoutMs 读取超时（毫秒）
     * @return 响应体字符串（UTF-8）
     * @throws IOException 网络或协议异常
     * @throws InterruptedException 线程中断
     */
    public static String postJson(
            String fullUrl, String apiKey, String jsonBody, int connectTimeoutMs, int readTimeoutMs)
            throws IOException, InterruptedException {
        HttpClient client =
                HttpClient.newBuilder().connectTimeout(Duration.ofMillis(connectTimeoutMs)).build();
        HttpRequest request =
                HttpRequest.newBuilder()
                        .uri(URI.create(fullUrl))
                        .timeout(Duration.ofMillis(readTimeoutMs))
                        .header("Content-Type", "application/json; charset=utf-8")
                        .header("Authorization", "Bearer " + apiKey)
                        .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                        .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() >= 400) {
            throw new IllegalStateException(
                    "OpenAI 兼容接口 HTTP " + response.statusCode() + "，响应体: " + truncate(response.body(), 2000));
        }
        return response.body();
    }

    /**
     * 流式 Chat Completions：请求体须含 {@code "stream": true}，按 SSE 行回调增量文本。
     *
     * @param onDelta 每收到一段 {@code choices[0].delta.content} 时调用
     */
    public static void streamPostJson(
            String fullUrl,
            String apiKey,
            String jsonBody,
            int connectTimeoutMs,
            int readTimeoutMs,
            Consumer<String> onDelta)
            throws IOException, InterruptedException {
        HttpClient client =
                HttpClient.newBuilder().connectTimeout(Duration.ofMillis(connectTimeoutMs)).build();
        HttpRequest request =
                HttpRequest.newBuilder()
                        .uri(URI.create(fullUrl))
                        .timeout(Duration.ofMillis(readTimeoutMs))
                        .header("Content-Type", "application/json; charset=utf-8")
                        .header("Authorization", "Bearer " + apiKey)
                        .header("Accept", "text/event-stream")
                        .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                        .build();
        HttpResponse<InputStream> response =
                client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() >= 400) {
            String errBody = new String(response.body().readAllBytes(), StandardCharsets.UTF_8);
            throw new IllegalStateException(
                    "OpenAI 兼容接口 HTTP " + response.statusCode() + "，响应体: " + truncate(errBody, 2000));
        }
        ObjectMapper mapper = new ObjectMapper();
        try (BufferedReader reader =
                new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.startsWith("data:")) {
                    continue;
                }
                String data = line.substring(5).trim();
                if (data.isEmpty() || "[DONE]".equals(data)) {
                    continue;
                }
                JsonNode root = mapper.readTree(data);
                JsonNode content = root.path("choices").path(0).path("delta").path("content");
                if (!content.isMissingNode() && !content.isNull()) {
                    String piece = content.asText();
                    if (!piece.isEmpty()) {
                        onDelta.accept(piece);
                    }
                }
            }
        }
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "…(truncated)";
    }
}
