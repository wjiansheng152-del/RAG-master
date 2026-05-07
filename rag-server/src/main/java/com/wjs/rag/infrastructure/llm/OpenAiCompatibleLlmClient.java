package com.wjs.rag.infrastructure.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wjs.rag.application.llm.LlmClient;
import com.wjs.rag.application.rag.SearchHitRow;
import com.wjs.rag.config.RagProperties;
import com.wjs.rag.infrastructure.openai.OpenAiHttpUtil;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 调用 OpenAI 兼容 {@code POST /v1/chat/completions}：将检索片段写入 system 提示，用户问题为 user 消息。
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.rag.llm", name = "provider", havingValue = "openai-compatible")
public class OpenAiCompatibleLlmClient implements LlmClient {

    private static final String SYSTEM_PREFIX =
            "你是企业知识库问答助手。请仅根据下列「检索到的片段」作答；若片段不足以回答，请明确说明并不要编造事实。\n\n【检索片段】\n";

    private final RagProperties ragProperties;
    private final ObjectMapper objectMapper;

    @PostConstruct
    void validateConfig() {
        RagProperties.Llm cfg = ragProperties.getLlm();
        if (cfg.getApiKey() == null || cfg.getApiKey().isBlank()) {
            throw new IllegalStateException(
                    "app.rag.llm.provider=openai-compatible 时必须配置 app.rag.llm.api-key（例如环境变量 RAG_LLM_API_KEY）");
        }
        if (cfg.getBaseUrl() == null || cfg.getBaseUrl().isBlank()) {
            throw new IllegalStateException("app.rag.llm.base-url 不能为空");
        }
    }

    @Override
    public String answer(String question, List<SearchHitRow> contextChunks) {
        if (contextChunks == null || contextChunks.isEmpty()) {
            return "未在知识库中找到与问题相关的片段。请尝试上传文档或调整问题表述。";
        }
        RagProperties.Llm cfg = ragProperties.getLlm();
        String base = trimTrailingSlash(cfg.getBaseUrl());
        String url = base + "/chat/completions";

        StringBuilder ctx = new StringBuilder();
        int n = 1;
        for (SearchHitRow row : contextChunks) {
            String excerpt = row.content().length() > 800 ? row.content().substring(0, 800) + "…" : row.content();
            ctx.append("--- 片段 ")
                    .append(n++)
                    .append(" ---\n")
                    .append(excerpt.replace("\r\n", "\n"))
                    .append("\n\n");
        }
        String systemContent = SYSTEM_PREFIX + ctx;

        ObjectNode root = objectMapper.createObjectNode();
        root.put("model", cfg.getModel());
        root.put("temperature", cfg.getTemperature());
        root.put("max_tokens", cfg.getMaxTokens());
        ArrayNode messages = root.putArray("messages");
        messages.add(
                objectMapper.createObjectNode().put("role", "system").put("content", systemContent));
        messages.add(
                objectMapper
                        .createObjectNode()
                        .put("role", "user")
                        .put("content", question == null ? "" : question));

        String jsonBody;
        try {
            jsonBody = objectMapper.writeValueAsString(root);
        } catch (IOException e) {
            throw new IllegalStateException("序列化对话请求失败", e);
        }
        String responseJson;
        try {
            responseJson =
                    OpenAiHttpUtil.postJson(
                            url, cfg.getApiKey(), jsonBody, cfg.getConnectTimeoutMs(), cfg.getReadTimeoutMs());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("调用大模型接口被中断", e);
        } catch (IOException e) {
            throw new IllegalStateException("调用大模型接口失败: " + e.getMessage(), e);
        }
        try {
            JsonNode tree = objectMapper.readTree(responseJson);
            JsonNode content = tree.path("choices").path(0).path("message").path("content");
            if (content.isMissingNode() || content.asText().isBlank()) {
                return "模型返回空内容，原始响应（截断）: " + truncate(responseJson, 1500);
            }
            return content.asText().trim();
        } catch (IOException e) {
            throw new IllegalStateException("解析对话 JSON 失败", e);
        }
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
