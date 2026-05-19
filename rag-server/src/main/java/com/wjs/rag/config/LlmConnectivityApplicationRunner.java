package com.wjs.rag.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wjs.rag.infrastructure.openai.OpenAiHttpUtil;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 在 {@code app.rag.llm.provider=openai-compatible} 且 {@link RagProperties.Llm#verifyOnStartup} 为 true 时，
 * 于启动后发起一次最小 Chat Completions 请求，验证网关地址与 API Key；失败则抛异常阻止启动。
 * <p>
 * 条件判断放在 {@link #run} 开头而非多个 {@code @ConditionalOnProperty}，因后者在同一元素上不可重复标注。
 */
@Slf4j
@Component
@Order(Integer.MAX_VALUE - 10)
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.rag.llm", name = "provider", havingValue = "openai-compatible")
public class LlmConnectivityApplicationRunner implements ApplicationRunner {

    private final RagProperties ragProperties;
    private final ObjectMapper objectMapper;

    @Override
    public void run(ApplicationArguments args) throws Exception {
        RagProperties.Llm cfg = ragProperties.getLlm();
        // 与 verify-on-startup 组合条件不能用多个 @ConditionalOnProperty（非可重复注解），故在此短路
        if (!cfg.isVerifyOnStartup()) {
            return;
        }
        String base = trimTrailingSlash(cfg.getBaseUrl());
        String url = base + "/chat/completions";

        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", cfg.getModel());
        body.put("max_tokens", 32);
        body.put("temperature", 0);
        ArrayNode messages = body.putArray("messages");
        messages.add(
                objectMapper
                        .createObjectNode()
                        .put("role", "user")
                        .put("content", "连通性检测：请仅回复 OK 两个大写字母，不要其它内容。"));

        String jsonBody = objectMapper.writeValueAsString(body);
        String responseJson;
        try {
            responseJson =
                    OpenAiHttpUtil.postJson(
                            url, cfg.getApiKey(), jsonBody, cfg.getConnectTimeoutMs(), cfg.getReadTimeoutMs());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("大模型连通性检测被中断", e);
        } catch (IOException e) {
            throw new IllegalStateException("大模型连通性检测请求失败: " + e.getMessage(), e);
        }

        JsonNode content =
                objectMapper.readTree(responseJson).path("choices").path(0).path("message").path("content");
        if (content.isMissingNode() || content.asText().isBlank()) {
            throw new IllegalStateException(
                    "大模型连通性检测失败：响应中无 choices[0].message.content，截断响应="
                            + truncate(responseJson, 800));
        }
        log.info(
                "大模型连通性检测成功：baseUrl={} model={} 回复摘要={}",
                cfg.getBaseUrl(),
                cfg.getModel(),
                truncate(content.asText().trim().replace('\n', ' '), 120));
    }

    private static String trimTrailingSlash(String u) {
        if (u == null) {
            return "";
        }
        return u.endsWith("/") ? u.substring(0, u.length() - 1) : u;
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
