package com.wjs.rag.infrastructure.llm;

import com.wjs.rag.application.llm.LlmClient;
import com.wjs.rag.application.rag.SearchHitRow;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Mock 回答：拼接上下文摘要，便于无模型环境验证 citations 链路。
 */
@Component
@ConditionalOnProperty(prefix = "app.rag.llm", name = "provider", havingValue = "mock", matchIfMissing = true)
public class MockLlmClient implements LlmClient {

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
}
