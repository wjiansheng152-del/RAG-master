package com.wjs.rag.infrastructure.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wjs.rag.application.llm.ChatTurn;
import com.wjs.rag.application.llm.LlmClient;
import com.wjs.rag.application.rag.SearchHitRow;
import com.wjs.rag.config.RagProperties;
import com.wjs.rag.infrastructure.openai.OpenAiHttpUtil;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 调用 OpenAI 兼容 Chat Completions（实际 URL 为 {@code {base-url}/chat/completions}）：{@code base-url} 可为
 * OpenAI（通常含 {@code /v1}）或 DeepSeek 官方 {@code https://api.deepseek.com} 等兼容网关。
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
                    "app.rag.llm.provider=openai-compatible 时必须配置 app.rag.llm.api-key（例如环境变量 RAG_LLM_API_KEY 或 DEEPSEEK_API_KEY）");
        }
        if (cfg.getBaseUrl() == null || cfg.getBaseUrl().isBlank()) {
            throw new IllegalStateException("app.rag.llm.base-url 不能为空");
        }
    }

    @Override
    public String answer(String question, List<SearchHitRow> contextChunks) {
        return answerWithHistory(question, contextChunks, List.of());
    }

    @Override
    public String answerWithHistory(String question, List<SearchHitRow> contextChunks, List<ChatTurn> history) {
        if (contextChunks == null || contextChunks.isEmpty()) {
            return "未在知识库中找到与问题相关的片段。请尝试上传文档或调整问题表述。";
        }
        RagProperties.Llm cfg = ragProperties.getLlm();
        String systemContent = SYSTEM_PREFIX + buildContextBlock(contextChunks);

        ObjectNode root = newChatRequestRoot(cfg);
        ArrayNode messages = root.putArray("messages");
        messages.add(objectMapper.createObjectNode().put("role", "system").put("content", systemContent));
        appendHistory(messages, history);
        messages.add(
                objectMapper
                        .createObjectNode()
                        .put("role", "user")
                        .put("content", question == null ? "" : question));
        return executeChatCompletion(root);
    }

    @Override
    public String streamAnswerWithHistory(
            String question,
            List<SearchHitRow> contextChunks,
            List<ChatTurn> history,
            Consumer<String> onDelta) {
        if (contextChunks == null || contextChunks.isEmpty()) {
            String empty = "未在知识库中找到与问题相关的片段。请尝试上传文档或调整问题表述。";
            if (onDelta != null) {
                onDelta.accept(empty);
            }
            return empty;
        }
        RagProperties.Llm cfg = ragProperties.getLlm();
        String systemContent = SYSTEM_PREFIX + buildContextBlock(contextChunks);

        ObjectNode root = newChatRequestRoot(cfg);
        root.put("stream", true);
        ArrayNode messages = root.putArray("messages");
        messages.add(objectMapper.createObjectNode().put("role", "system").put("content", systemContent));
        appendHistory(messages, history);
        messages.add(
                objectMapper
                        .createObjectNode()
                        .put("role", "user")
                        .put("content", question == null ? "" : question));
        return executeStreamChatCompletion(root, onDelta);
    }

    private String buildContextBlock(List<SearchHitRow> contextChunks) {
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
        return ctx.toString();
    }

    private void appendHistory(ArrayNode messages, List<ChatTurn> history) {
        if (history == null) {
            return;
        }
        for (ChatTurn turn : history) {
            if (turn == null || turn.content() == null || turn.content().isBlank()) {
                continue;
            }
            String role = "assistant".equalsIgnoreCase(turn.role()) ? "assistant" : "user";
            messages.add(objectMapper.createObjectNode().put("role", role).put("content", turn.content()));
        }
    }

    @Override
    public String completeDirect(String userMessage) {
        RagProperties.Llm cfg = ragProperties.getLlm();
        ObjectNode root = newChatRequestRoot(cfg);
        // 单条 user，便于联调 DeepSeek 等网关，不经过 RAG
        ArrayNode messages = root.putArray("messages");
        messages.add(
                objectMapper
                        .createObjectNode()
                        .put("role", "user")
                        .put("content", userMessage == null ? "" : userMessage));
        // 直连联调时限制输出长度，避免误耗 token
        root.put("max_tokens", Math.min(cfg.getMaxTokens(), 1024));
        return executeChatCompletion(root);
    }

    /** 组装除 messages 外的公共字段（由调用方再写入 messages）。 */
    private ObjectNode newChatRequestRoot(RagProperties.Llm cfg) {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("model", cfg.getModel());
        root.put("temperature", cfg.getTemperature());
        root.put("max_tokens", cfg.getMaxTokens());
        return root;
    }

    /** 流式请求：增量回调并返回完整文本。 */
    private String executeStreamChatCompletion(ObjectNode root, Consumer<String> onDelta) {
        RagProperties.Llm cfg = ragProperties.getLlm();
        String base = trimTrailingSlash(cfg.getBaseUrl());
        String url = base + "/chat/completions";
        String jsonBody;
        try {
            jsonBody = objectMapper.writeValueAsString(root);
        } catch (IOException e) {
            throw new IllegalStateException("序列化对话请求失败", e);
        }
        StringBuilder full = new StringBuilder();
        try {
            OpenAiHttpUtil.streamPostJson(
                    url,
                    cfg.getApiKey(),
                    jsonBody,
                    cfg.getConnectTimeoutMs(),
                    cfg.getReadTimeoutMs(),
                    piece -> {
                        full.append(piece);
                        if (onDelta != null) {
                            onDelta.accept(piece);
                        }
                    });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("流式调用大模型被中断", e);
        } catch (IOException e) {
            throw new IllegalStateException("流式调用大模型失败: " + e.getMessage(), e);
        }
        if (full.isEmpty()) {
            return "模型返回空内容（流式）";
        }
        return full.toString().trim();
    }

    /** 发送请求并解析 choices[0].message.content。 */
    private String executeChatCompletion(ObjectNode root) {
        RagProperties.Llm cfg = ragProperties.getLlm();
        String base = trimTrailingSlash(cfg.getBaseUrl());
        String url = base + "/chat/completions";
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
