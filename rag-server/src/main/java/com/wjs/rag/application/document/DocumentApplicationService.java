package com.wjs.rag.application.document;

import com.wjs.rag.application.document.DocumentDeleteImpact.SessionReference;
import com.wjs.rag.application.ingest.IngestMessage;
import com.wjs.rag.application.ingest.IngestPublisher;
import com.wjs.rag.domain.model.DocumentEntity;
import com.wjs.rag.domain.model.DocumentStatus;
import com.wjs.rag.domain.model.TenantEntity;
import com.wjs.rag.domain.security.AppPrincipal;
import com.wjs.rag.domain.model.ChatSessionDocumentEntity;
import com.wjs.rag.domain.model.ChatSessionEntity;
import com.wjs.rag.infrastructure.persistence.ChatSessionDocumentRepository;
import com.wjs.rag.infrastructure.persistence.DocumentRepository;
import com.wjs.rag.infrastructure.persistence.TenantRepository;
import com.wjs.rag.infrastructure.rag.PgChunkRepository;
import com.wjs.rag.infrastructure.storage.S3ObjectStorageService;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文档上传：写入 MinIO、落 MySQL、投递 MQ；仅允许操作本租户数据。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentApplicationService {

    private final DocumentRepository documentRepository;
    private final TenantRepository tenantRepository;
    private final S3ObjectStorageService objectStorageService;
    private final IngestPublisher ingestPublisher;
    private final com.wjs.rag.config.MinioProperties minioProperties;
    private final PgChunkRepository pgChunkRepository;
    private final ChatSessionDocumentRepository chatSessionDocumentRepository;

    @Transactional
    public DocumentUploadResult upload(MultipartFile file, String dept) throws Exception {
        if (file == null || file.isEmpty() || file.getSize() <= 0) {
            throw new IllegalArgumentException("上传文件为空，请重新选择有效文件");
        }
        AppPrincipal p = principal();
        TenantEntity tenant = tenantRepository.findById(p.getTenantId()).orElseThrow();

        String docId = DocumentEntity.newId();
        // 对象键使用 docId + 扩展名，避免中文文件名在存储路径上引发异常或 0 字节上传
        String objectKey = p.getTenantId() + "/" + docId + "/" + resolveStoredFilename(file.getOriginalFilename(), docId);

        try (InputStream in = file.getInputStream()) {
            objectStorageService.put(objectKey, in, file.getSize(), file.getContentType());
        }

        DocumentEntity doc = new DocumentEntity();
        doc.setId(docId);
        doc.setTenant(tenant);
        doc.setFilename(file.getOriginalFilename());
        doc.setBucket(minioProperties.getBucket());
        doc.setObjectKey(objectKey);
        doc.setDocVersion(1);
        doc.setStatus(DocumentStatus.PENDING);
        doc.setDept(dept != null && !dept.isBlank() ? dept : "ALL");
        doc.setContentType(file.getContentType());
        documentRepository.save(doc);

        IngestMessage ingestMessage =
                new IngestMessage(p.getTenantId(), docId, 1, minioProperties.getBucket(), objectKey);
        // 须在 MySQL 事务提交后再投递 MQ，否则消费者可能先于 commit 执行而查不到文档（状态一直 PENDING）
        publishIngestAfterCommit(ingestMessage);

        return new DocumentUploadResult(docId, doc.getStatus().name(), doc.getDocVersion());
    }

    /**
     * 覆盖更新文档：上传新文件、版本号 +1、清除旧向量并重新投递入库；同步更新所有引用该文档的会话绑定版本。
     */
    @Transactional
    public DocumentUploadResult replaceContent(String documentId, MultipartFile file) throws Exception {
        if (file == null || file.isEmpty() || file.getSize() <= 0) {
            throw new IllegalArgumentException("上传文件为空，请重新选择有效文件");
        }
        AppPrincipal p = principal();
        DocumentEntity doc = documentRepository
                .findById(documentId)
                .orElseThrow(() -> new IllegalArgumentException("文档不存在"));
        if (!doc.getTenant().getId().equals(p.getTenantId())) {
            throw new IllegalArgumentException("无权操作该文档");
        }
        if (doc.getStatus() == DocumentStatus.DELETED) {
            throw new IllegalArgumentException("文档已删除，无法更新");
        }

        String oldObjectKey = doc.getObjectKey();
        int newVersion = doc.getDocVersion() + 1;
        String objectKey =
                p.getTenantId()
                        + "/"
                        + doc.getId()
                        + "/v"
                        + newVersion
                        + "/"
                        + resolveStoredFilename(file.getOriginalFilename(), doc.getId());

        try (InputStream in = file.getInputStream()) {
            objectStorageService.put(objectKey, in, file.getSize(), file.getContentType());
        }

        long tenantId = doc.getTenant().getId();
        pgChunkRepository.deleteAllByDoc(tenantId, UUID.fromString(doc.getId()));

        doc.setFilename(file.getOriginalFilename());
        doc.setContentType(file.getContentType());
        doc.setObjectKey(objectKey);
        doc.setDocVersion(newVersion);
        doc.setStatus(DocumentStatus.PENDING);
        documentRepository.save(doc);

        syncSessionBindingsDocVersion(doc.getId(), newVersion);

        if (oldObjectKey != null && !oldObjectKey.isBlank() && !oldObjectKey.equals(objectKey)) {
            try {
                objectStorageService.delete(oldObjectKey);
            } catch (Exception ex) {
                log.warn("删除旧版 MinIO 对象失败 docId={} key={}", doc.getId(), oldObjectKey, ex);
            }
        }

        IngestMessage ingestMessage =
                new IngestMessage(tenantId, doc.getId(), newVersion, minioProperties.getBucket(), objectKey);
        publishIngestAfterCommit(ingestMessage);

        return new DocumentUploadResult(doc.getId(), doc.getStatus().name(), doc.getDocVersion());
    }

    /** 将该文档在所有会话绑定中的版本号同步为最新值。 */
    private void syncSessionBindingsDocVersion(String docId, int docVersion) {
        for (ChatSessionDocumentEntity link : chatSessionDocumentRepository.findByDocId(docId)) {
            link.setDocVersion(docVersion);
            chatSessionDocumentRepository.save(link);
        }
    }

    @Transactional(readOnly = true)
    public List<DocumentEntity> listMine() {
        AppPrincipal p = principal();
        return documentRepository.findByTenant_IdOrderByCreatedAtDesc(p.getTenantId()).stream()
                .filter(d -> d.getStatus() != DocumentStatus.DELETED)
                .toList();
    }

    /**
     * 删除前预览：列出各文档被哪些会话引用（不执行删除）。
     */
    @Transactional(readOnly = true)
    public List<DocumentDeleteImpact> previewDelete(List<String> docIds) {
        if (docIds == null || docIds.isEmpty()) {
            throw new IllegalArgumentException("请至少选择一个文档");
        }
        AppPrincipal p = principal();
        List<String> distinct = docIds.stream().distinct().toList();
        Map<String, DocumentEntity> docs = loadOwnedDocuments(distinct, p.getTenantId());
        Map<String, List<SessionReference>> refsByDoc = loadSessionReferences(distinct, p.getTenantId());
        List<DocumentDeleteImpact> impacts = new ArrayList<>();
        for (String id : distinct) {
            DocumentEntity doc = docs.get(id);
            if (doc == null) {
                continue;
            }
            impacts.add(new DocumentDeleteImpact(
                    doc.getId(), doc.getFilename(), refsByDoc.getOrDefault(id, List.of())));
        }
        return impacts;
    }

    /**
     * 永久删除文档：清除 MinIO 对象与 PG 向量块，MySQL 标记为 DELETED（保留绑定关系供会话提示）。
     */
    @Transactional
    public DocumentDeleteResult deleteDocuments(List<String> docIds) {
        if (docIds == null || docIds.isEmpty()) {
            throw new IllegalArgumentException("请至少选择一个文档");
        }
        AppPrincipal p = principal();
        List<String> deleted = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        for (String id : docIds.stream().distinct().toList()) {
            DocumentEntity doc = documentRepository.findById(id).orElse(null);
            if (doc == null || !doc.getTenant().getId().equals(p.getTenantId())) {
                skipped.add(id);
                continue;
            }
            if (doc.getStatus() == DocumentStatus.DELETED) {
                skipped.add(id);
                continue;
            }
            purgeDocumentStorage(doc);
            doc.setStatus(DocumentStatus.DELETED);
            documentRepository.save(doc);
            deleted.add(id);
        }
        return new DocumentDeleteResult(deleted, skipped);
    }

    /** 判断文档是否可用于 RAG 检索。 */
    public static boolean isAvailableForRag(DocumentEntity doc) {
        return doc != null && doc.getStatus() == DocumentStatus.INDEXED;
    }

    private void purgeDocumentStorage(DocumentEntity doc) {
        long tenantId = doc.getTenant().getId();
        UUID docUuid = UUID.fromString(doc.getId());
        String objectKey = doc.getObjectKey();
        if (objectKey != null && !objectKey.isBlank()) {
            try {
                objectStorageService.delete(objectKey);
            } catch (Exception ex) {
                log.warn("删除 MinIO 对象失败 docId={} key={}", doc.getId(), objectKey, ex);
            }
        }
        pgChunkRepository.deleteAllByDoc(tenantId, docUuid);
    }

    private Map<String, DocumentEntity> loadOwnedDocuments(List<String> docIds, Long tenantId) {
        Map<String, DocumentEntity> map = new LinkedHashMap<>();
        for (String id : docIds) {
            documentRepository.findById(id).filter(d -> d.getTenant().getId().equals(tenantId)).ifPresent(d -> map.put(id, d));
        }
        return map;
    }

    private Map<String, List<SessionReference>> loadSessionReferences(List<String> docIds, Long tenantId) {
        List<ChatSessionDocumentEntity> links =
                chatSessionDocumentRepository.findByDocIdInAndSessionTenantId(docIds, tenantId);
        Map<String, LinkedHashSet<SessionReference>> map = new LinkedHashMap<>();
        for (ChatSessionDocumentEntity link : links) {
            ChatSessionEntity session = link.getSession();
            if (session == null) {
                continue;
            }
            SessionReference ref = new SessionReference(session.getId(), session.getTitle());
            map.computeIfAbsent(link.getDocId(), k -> new LinkedHashSet<>()).add(ref);
        }
        Map<String, List<SessionReference>> result = new LinkedHashMap<>();
        map.forEach((k, v) -> result.put(k, List.copyOf(v)));
        return result;
    }

    /**
     * 生成 MinIO 对象文件名：保留原扩展名，主体用 docId，原始中文名仍写在 MySQL filename 字段。
     */
    private static String resolveStoredFilename(String originalFilename, String docId) {
        if (originalFilename == null || originalFilename.isBlank()) {
            return docId;
        }
        int dot = originalFilename.lastIndexOf('.');
        if (dot > 0 && dot < originalFilename.length() - 1) {
            return docId + originalFilename.substring(dot);
        }
        return docId;
    }

    /**
     * 事务提交后发布入库消息，避免与 {@link com.wjs.rag.application.ingest.IngestListener} 竞态。
     */
    private void publishIngestAfterCommit(IngestMessage message) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    ingestPublisher.publish(message);
                }
            });
        } else {
            ingestPublisher.publish(message);
        }
    }

    private AppPrincipal principal() {
        Object auth = SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        if (auth instanceof AppPrincipal ap) {
            return ap;
        }
        throw new IllegalStateException("未登录");
    }
}
