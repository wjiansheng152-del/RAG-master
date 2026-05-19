package com.wjs.rag.application.llm;

import com.wjs.rag.application.rag.SearchHitRow;
import java.util.List;
import java.util.function.Consumer;

/**
 * 大模型生成：v0 使用 Mock；可换为 OpenAI 兼容 HTTP（含 DeepSeek）。
 */
public interface LlmClient {

    /**
     * 基于 RAG 检索片段生成回答（无片段时由实现类决定是否仍调用网关）。
     */
    String answer(String question, List<SearchHitRow> contextChunks);

    /**
     * 带会话历史的 RAG 回答：在 {@link #answer(String, List)} 基础上附加此前 user/assistant 轮次。
     *
     * @param history 不含当前问题；按时间正序
     */
    default String answerWithHistory(String question, List<SearchHitRow> contextChunks, List<ChatTurn> history) {
        return answer(question, contextChunks);
    }

    /**
     * 流式生成：通过 {@code onDelta} 推送增量文本；返回完整拼接结果。
     */
    default String streamAnswerWithHistory(
            String question,
            List<SearchHitRow> contextChunks,
            List<ChatTurn> history,
            Consumer<String> onDelta) {
        String full = answerWithHistory(question, contextChunks, history);
        if (onDelta != null && full != null) {
            onDelta.accept(full);
        }
        return full;
    }

    /**
     * 无检索上下文的单轮对话：直接请求 Chat Completions，用于联调真实网关（如 DeepSeek）或简单对话；
     * 与 {@link #answer} 区分，不依赖 PostgreSQL 命中片段。
     */
    String completeDirect(String userMessage);
}
