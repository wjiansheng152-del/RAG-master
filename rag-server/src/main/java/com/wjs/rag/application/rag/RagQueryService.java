package com.wjs.rag.application.rag;

import com.wjs.rag.application.embedding.EmbeddingService;
import com.wjs.rag.application.llm.LlmClient;
import com.wjs.rag.domain.security.AppPrincipal;
import com.wjs.rag.infrastructure.rag.PgChunkRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
        AppPrincipal p = principal();
        float[] qv = embeddingService.embed(question);
        List<SearchHitRow> vec = pgChunkRepository.searchVector(p.getTenantId(), p.getDept(), qv, K_VEC);
        List<SearchHitRow> fts = pgChunkRepository.searchFts(p.getTenantId(), p.getDept(), question, K_FT);
        List<SearchHitRow> merged = RrfMerger.merge(vec, fts, TOP_CONTEXT);
        String answer = llmClient.answer(question, merged);
        List<CitationDto> citations = toCitations(merged);
        return new ChatResult(answer, citations);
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
