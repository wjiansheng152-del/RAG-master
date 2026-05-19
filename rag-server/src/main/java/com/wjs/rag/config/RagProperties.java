package com.wjs.rag.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * RAG 相关可调参数（与架构冻结对齐的默认值放在此，便于环境覆盖）。
 * <p>
 * 真模型：将 {@link Embedding#provider} / {@link Llm#provider} 设为 {@code openai-compatible}，
 * 并配置对应 {@code base-url}、{@code api-key}、{@code model}；密钥建议仅通过环境变量注入。
 */
@Data
@ConfigurationProperties(prefix = "app.rag")
public class RagProperties {

    /** 向量维度，需与 PostgreSQL rag_chunk.embedding 定义及嵌入模型输出一致 */
    private int embeddingDimension = 384;

    private String ingestExchange = "rag.topic";

    private String ingestRoutingKey = "ingest.document";

    private String ingestQueue = "ingest.document.q";

    /** 文本转向量：默认 mock；可选 openai-compatible（POST /v1/embeddings） */
    private Embedding embedding = new Embedding();

    /** 生成回答：默认 mock；可选 openai-compatible（POST /v1/chat/completions） */
    private Llm llm = new Llm();

    @Data
    public static class Embedding {
        /**
         * {@code mock}：本地确定性向量；{@code openai-compatible}：OpenAI 兼容 Embeddings API。
         */
        private String provider = "mock";

        /** 网关根路径，须含版本前缀，例如 https://api.openai.com/v1 或内网代理地址 */
        private String baseUrl = "https://api.openai.com/v1";

        /** API Key；生产请用 {@code RAG_EMBEDDING_API_KEY} 等环境变量覆盖，勿写入仓库 */
        private String apiKey = "";

        /** 嵌入模型名，需与 {@link RagProperties#embeddingDimension} 输出维度一致 */
        private String model = "text-embedding-3-small";

        /** 建立 TCP 连接超时（毫秒） */
        private int connectTimeoutMs = 10_000;

        /** 读响应超时（毫秒） */
        private int readTimeoutMs = 60_000;

        /**
         * 可选：部分模型（如 text-embedding-3-small）支持缩短输出维度，须与 {@link RagProperties#embeddingDimension} 一致。
         */
        private Integer dimensions;
    }

    @Data
    public static class Llm {
        /** {@code mock}：本地拼接；{@code openai-compatible}：Chat Completions API */
        private String provider = "mock";

        private String baseUrl = "https://api.openai.com/v1";

        /** API Key；生产请用 {@code RAG_LLM_API_KEY} 等环境变量覆盖 */
        private String apiKey = "";

        private String model = "gpt-4o-mini";

        /** 采样温度 */
        private double temperature = 0.3;

        /** 生成上限 token（兼容多数网关的 max_tokens 字段） */
        private int maxTokens = 2048;

        private int connectTimeoutMs = 10_000;

        private int readTimeoutMs = 120_000;

        /**
         * 是否在应用启动完成后立即发送一条极小对话，用于校验 {@code base-url} 与 {@code api-key} 是否可用
         * （例如对接 DeepSeek 时先跑通鉴权）。生产环境建议保持 false，仅在联调时开启。
         */
        private boolean verifyOnStartup = false;
    }
}
