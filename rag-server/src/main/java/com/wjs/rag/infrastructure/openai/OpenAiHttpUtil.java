package com.wjs.rag.infrastructure.openai;

import java.io.IOException;
import java.net.URI;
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

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "…(truncated)";
    }
}
