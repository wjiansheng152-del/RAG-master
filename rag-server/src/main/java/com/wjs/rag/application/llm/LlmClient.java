package com.wjs.rag.application.llm;

import com.wjs.rag.application.rag.SearchHitRow;
import java.util.List;

/**
 * 大模型生成：v0 使用 Mock；后续可换为内网 Chat HTTP 客户端。
 */
public interface LlmClient {

    String answer(String question, List<SearchHitRow> contextChunks);
}
