package com.wjs.rag.application.ingest;

import com.wjs.rag.application.embedding.EmbeddingService;
import com.wjs.rag.config.RagProperties;
import com.wjs.rag.domain.model.DocumentEntity;
import com.wjs.rag.domain.model.DocumentStatus;
import com.wjs.rag.infrastructure.persistence.DocumentRepository;
import com.wjs.rag.infrastructure.rag.PgChunkRepository;
import com.wjs.rag.infrastructure.storage.S3ObjectStorageService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

/**
 * 消费入库消息：拉取 OSS → 解析 → 分块 → Embedding → 写 PostgreSQL，并回写 MySQL 文档状态。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class IngestListener {

    private final DocumentRepository documentRepository;
    private final S3ObjectStorageService objectStorageService;
    private final TextExtractor textExtractor;
    private final ChunkSplitter chunkSplitter;
    private final EmbeddingService embeddingService;
    private final PgChunkRepository pgChunkRepository;
    private final RagProperties ragProperties;

    @RabbitListener(queues = "${app.rag.ingest-queue}")
    public void onMessage(IngestMessage msg) {
        try {
            handle(msg);
        } catch (Exception e) {
            log.error("入库失败 documentId={}", msg.documentId(), e);
            markFailed(msg.documentId());
        }
    }

    private void handle(IngestMessage msg) throws Exception {
        DocumentEntity doc =
                documentRepository.findById(msg.documentId()).orElseThrow(() -> new IllegalArgumentException("文档不存在"));
        if (doc.getStatus() == DocumentStatus.DELETED) {
            log.info("文档已删除，跳过入库: {}", msg.documentId());
            return;
        }
        if (msg.docVersion() != doc.getDocVersion()) {
            log.info(
                    "跳过过期入库消息 documentId={} msgVersion={} currentVersion={}",
                    msg.documentId(),
                    msg.docVersion(),
                    doc.getDocVersion());
            return;
        }
        if (doc.getStatus() == DocumentStatus.INDEXED) {
            log.info("文档已索引，跳过: {}", msg.documentId());
            return;
        }
        long tenantId = doc.getTenant().getId();
        UUID docUuid = UUID.fromString(doc.getId());

        doc.setStatus(DocumentStatus.INDEXING);
        documentRepository.save(doc);

        byte[] bytes = objectStorageService.getBytes(msg.objectKey());
        String plain = textExtractor.extract(doc.getContentType(), doc.getFilename(), bytes);
        List<String> pieces = chunkSplitter.split(plain);
        if (pieces.isEmpty()) {
            throw new IllegalArgumentException(
                    "未能从文档中提取有效文本（可能为空文件、扫描版 PDF 或不受支持的编码）: " + doc.getFilename());
        }

        pgChunkRepository.deleteAllByDoc(tenantId, docUuid);

        Map<String, Object> baseMeta = new HashMap<>();
        baseMeta.put("dept", doc.getDept());
        baseMeta.put("docId", doc.getId());
        baseMeta.put("docVersion", doc.getDocVersion());
        baseMeta.put("filename", doc.getFilename());
        baseMeta.put("embedding_model_id", resolveEmbeddingModelId());

        int idx = 0;
        for (String piece : pieces) {
            float[] vec = embeddingService.embed(piece);
            Map<String, Object> meta = new HashMap<>(baseMeta);
            meta.put("chunkIndex", idx++);
            pgChunkRepository.insertChunk(UUID.randomUUID(), tenantId, docUuid, doc.getDocVersion(), piece, vec, meta);
        }

        doc.setStatus(DocumentStatus.INDEXED);
        documentRepository.save(doc);
    }

    /** 写入分块元数据，便于排查当时使用的嵌入通道与模型名。 */
    private String resolveEmbeddingModelId() {
        RagProperties.Embedding emb = ragProperties.getEmbedding();
        if ("openai-compatible".equalsIgnoreCase(emb.getProvider())) {
            return "openai-compatible:" + emb.getModel();
        }
        return "mock-embedding-v0";
    }

    private void markFailed(String documentId) {
        documentRepository
                .findById(documentId)
                .ifPresentOrElse(
                        d -> {
                            d.setStatus(DocumentStatus.FAILED);
                            documentRepository.save(d);
                        },
                        () -> log.warn("入库失败且无法更新状态（文档可能尚未提交或 id 无效）: {}", documentId));
    }
}
