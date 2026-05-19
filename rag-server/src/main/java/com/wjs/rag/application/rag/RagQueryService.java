package com.wjs.rag.application.rag;

import com.wjs.rag.application.embedding.EmbeddingService;
import com.wjs.rag.application.llm.ChatTurn;
import com.wjs.rag.application.llm.LlmClient;
import com.wjs.rag.domain.security.AppPrincipal;
import com.wjs.rag.infrastructure.rag.PgChunkRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * 问答编排：Embedding 问题 → 混合检索（RRF）→ Mock LLM → citations。
 */
@Service
@RequiredArgsConstructor
public class RagQueryService {

    private static final int K_VEC = 30;
    private static final int K_FT = 30;
    private static final int TOP_CONTEXT = 10;

    private final EmbeddingService embeddingService;
    private final PgChunkRepository pgChunkRepository;
    private final LlmClient llmClient;

    public ChatResult query(String question) {
        return query(question, null, List.of());
    }

    /**
     * 在指定文档范围内检索并生成回答，可携带多轮历史。
     *
     * @param docIds 会话绑定的文档 UUID；为空则检索租户下全部可见 chunk
     */
    public ChatResult query(String question, List<UUID> docIds, List<ChatTurn> history) {
        AppPrincipal p = principal();
        float[] qv = embeddingService.embed(question);
        List<SearchHitRow> vec = pgChunkRepository.searchVector(p.getTenantId(), p.getDept(), docIds, qv, K_VEC);
        List<SearchHitRow> fts = pgChunkRepository.searchFts(p.getTenantId(), p.getDept(), docIds, question, K_FT);
        List<SearchHitRow> merged = RrfMerger.merge(vec, fts, TOP_CONTEXT);
        String answer =
                history == null || history.isEmpty()
                        ? llmClient.answer(question, merged)
                        : llmClient.answerWithHistory(question, merged, history);
        List<CitationDto> citations = toCitations(merged);
        return new ChatResult(answer, citations);
    }

    /**
     * 仅检索与合并片段，不调用大模型（供流式问答先拿到 citations）。
     */
    public RetrievalResult retrieve(String question, List<UUID> docIds) {
        AppPrincipal p = principal();
        float[] qv = embeddingService.embed(question);
        List<SearchHitRow> vec = pgChunkRepository.searchVector(p.getTenantId(), p.getDept(), docIds, qv, K_VEC);
        List<SearchHitRow> fts = pgChunkRepository.searchFts(p.getTenantId(), p.getDept(), docIds, question, K_FT);
        List<SearchHitRow> merged = RrfMerger.merge(vec, fts, TOP_CONTEXT);
        return new RetrievalResult(merged, toCitations(merged));
    }

    /**
     * 在已有检索结果上流式生成回答。
     *
     * @return 完整拼接文本
     */
    public String streamGenerate(
            String question,
            RetrievalResult retrieval,
            List<ChatTurn> history,
            Consumer<String> onDelta) {
        List<SearchHitRow> merged = retrieval.chunks();
        if (merged == null || merged.isEmpty()) {
            String empty = "未在知识库中找到与问题相关的片段。请尝试上传文档或调整问题表述。";
            if (onDelta != null) {
                onDelta.accept(empty);
            }
            return empty;
        }
        List<ChatTurn> hist = history == null ? List.of() : history;
        return llmClient.streamAnswerWithHistory(question, merged, hist, onDelta);
    }

    private List<CitationDto> toCitations(List<SearchHitRow> rows) {
        List<CitationDto> list = new ArrayList<>();
        for (SearchHitRow row : rows) {
            Map<String, Object> m = row.metadata();
            String docId = m.getOrDefault("docId", "").toString();
            int version = 1;
            Object dv = m.get("docVersion");
            if (dv instanceof Number num) {
                version = num.intValue();
            }
            String filename = m.getOrDefault("filename", "").toString();
            String excerpt = row.content().length() > 200 ? row.content().substring(0, 200) + "…" : row.content();
            list.add(new CitationDto(
                    row.id().toString(),
                    docId,
                    version,
                    filename,
                    null,
                    null,
                    "",
                    filename,
                    excerpt));
        }
        return list;
    }

    private AppPrincipal principal() {
        Object auth = SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        if (auth instanceof AppPrincipal ap) {
            return ap;
        }
        throw new IllegalStateException("未登录");
    }

    public record ChatResult(String answer, List<CitationDto> citations) {}

    /** 检索阶段结果：上下文片段与 citations。 */
    public record RetrievalResult(List<SearchHitRow> chunks, List<CitationDto> citations) {}

    public record CitationDto(
            String chunkId,
            String docId,
            int docVersion,
            String title,
            Integer pageFrom,
            Integer pageTo,
            String sectionPath,
            String sourceUri,
            String excerpt) {}
}
