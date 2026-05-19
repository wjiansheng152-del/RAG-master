package com.wjs.rag.infrastructure.llm;

import com.wjs.rag.application.llm.ChatTurn;
import com.wjs.rag.application.llm.LlmClient;
import com.wjs.rag.application.rag.SearchHitRow;
import java.util.List;
import java.util.function.Consumer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Mock 回答：拼接上下文摘要，便于无模型环境验证 citations 链路。
 */
@Component
@ConditionalOnProperty(prefix = "app.rag.llm", name = "provider", havingValue = "mock", matchIfMissing = true)
public class MockLlmClient implements LlmClient {

    @Override
    public String streamAnswerWithHistory(
            String question,
            List<SearchHitRow> contextChunks,
            List<ChatTurn> history,
            Consumer<String> onDelta) {
        String full = answerWithHistory(question, contextChunks, history);
        if (onDelta != null && full != null) {
            int step = 12;
            for (int i = 0; i < full.length(); i += step) {
                onDelta.accept(full.substring(i, Math.min(i + step, full.length())));
            }
        }
        return full;
    }

    @Override
    public String answerWithHistory(String question, List<SearchHitRow> contextChunks, List<ChatTurn> history) {
        String base = answer(question, contextChunks);
        if (history == null || history.isEmpty()) {
            return base;
        }
        return base + "\n（Mock：已附带 " + history.size() + " 条历史轮次）";
    }

    @Override
    public String answer(String question, List<SearchHitRow> contextChunks) {
        if (contextChunks == null || contextChunks.isEmpty()) {
            return "未在知识库中找到与问题相关的片段（MockLlm）。请尝试上传文档或调整问题表述。";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("【Mock 回答】根据检索到的 ").append(contextChunks.size()).append(" 条片段，与问题「")
                .append(question)
                .append("」相关的要点如下：\n");
        int n = 1;
        for (SearchHitRow row : contextChunks) {
            String excerpt = row.content().length() > 200 ? row.content().substring(0, 200) + "…" : row.content();
            sb.append(n++).append(". ").append(excerpt.replace("\n", " ")).append("\n");
        }
        return sb.toString().trim();
    }

    @Override
    public String completeDirect(String userMessage) {
        return "【Mock 直连】收到：" + (userMessage == null ? "" : userMessage);
    }
}
