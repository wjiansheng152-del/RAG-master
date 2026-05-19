package com.wjs.rag.infrastructure.embedding;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wjs.rag.application.embedding.EmbeddingService;
import com.wjs.rag.config.RagProperties;
import com.wjs.rag.infrastructure.openai.OpenAiHttpUtil;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.util.Arrays;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * 调用 OpenAI 兼容 {@code POST /v1/embeddings}，将返回向量做 L2 归一化后与检索链路对齐。
 */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.rag.embedding", name = "provider", havingValue = "openai-compatible")
public class OpenAiCompatibleEmbeddingService implements EmbeddingService {

    private final RagProperties ragProperties;
    private final ObjectMapper objectMapper;

    @PostConstruct
    void validateConfig() {
        RagProperties.Embedding cfg = ragProperties.getEmbedding();
        if (cfg.getApiKey() == null || cfg.getApiKey().isBlank()) {
            throw new IllegalStateException(
                    "app.rag.embedding.provider=openai-compatible 时必须配置 app.rag.embedding.api-key（例如环境变量 RAG_EMBEDDING_API_KEY）");
        }
        if (cfg.getBaseUrl() == null || cfg.getBaseUrl().isBlank()) {
            throw new IllegalStateException("app.rag.embedding.base-url 不能为空");
        }
    }

    @Override
    public float[] embed(String text) {
        RagProperties.Embedding cfg = ragProperties.getEmbedding();
        String base = trimTrailingSlash(cfg.getBaseUrl());
        String url = base + "/embeddings";
        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", cfg.getModel());
        body.put("input", text == null ? "" : text);
        if (cfg.getDimensions() != null && cfg.getDimensions() > 0) {
            body.put("dimensions", cfg.getDimensions());
        }
        String json;
        try {
            json =
                    OpenAiHttpUtil.postJson(
                            url, cfg.getApiKey(), objectMapper.writeValueAsString(body), cfg.getConnectTimeoutMs(), cfg.getReadTimeoutMs());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("调用嵌入接口被中断", e);
        } catch (IOException e) {
            throw new IllegalStateException("调用嵌入接口失败: " + e.getMessage(), e);
        }
        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode arr = root.path("data").path(0).path("embedding");
            if (!arr.isArray() || arr.isEmpty()) {
                throw new IllegalStateException("嵌入响应缺少 data[0].embedding 数组: " + truncate(json, 2000));
            }
            int dim = ragProperties.getEmbeddingDimension();
            float[] v = new float[dim];
            int n = arr.size();
            if (n != dim) {
                throw new IllegalStateException(
                        "嵌入维度与 app.rag.embedding-dimension 不一致：模型返回 " + n + "，配置为 " + dim + "，请调整模型或维度配置");
            }
            for (int i = 0; i < dim; i++) {
                v[i] = (float) arr.get(i).asDouble();
            }
            normalizeL2(v);
            return v;
        } catch (IOException e) {
            throw new IllegalStateException("解析嵌入 JSON 失败", e);
        }
    }

    private static String trimTrailingSlash(String u) {
        if (u == null) {
            return "";
        }
        return u.endsWith("/") ? u.substring(0, u.length() - 1) : u;
    }

    private static void normalizeL2(float[] v) {
        double sum = 0;
        for (float f : v) {
            sum += (double) f * f;
        }
        double norm = Math.sqrt(sum);
        if (norm < 1e-9) {
            Arrays.fill(v, 0f);
            if (v.length > 0) {
                v[0] = 1f;
            }
            return;
        }
        for (int i = 0; i < v.length; i++) {
            v[i] = (float) (v[i] / norm);
        }
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
