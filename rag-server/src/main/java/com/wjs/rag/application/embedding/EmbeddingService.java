package com.wjs.rag.application.embedding;

/**
 * 文本转向量：v0 为可替换的本地确定性 Mock，便于无模型环境跑通链路；后续可换为内网 HTTP 实现。
 */
public interface EmbeddingService {

    /**
     * 返回已 L2 归一化的向量（维度与 app.rag.embedding-dimension 一致）。
     */
    float[] embed(String text);
}
