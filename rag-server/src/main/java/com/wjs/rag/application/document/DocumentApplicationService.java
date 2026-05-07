package com.wjs.rag.application.document;

import com.wjs.rag.application.ingest.IngestMessage;
import com.wjs.rag.application.ingest.IngestPublisher;
import com.wjs.rag.domain.model.DocumentEntity;
import com.wjs.rag.domain.model.DocumentStatus;
import com.wjs.rag.domain.model.TenantEntity;
import com.wjs.rag.domain.security.AppPrincipal;
import com.wjs.rag.infrastructure.persistence.DocumentRepository;
import com.wjs.rag.infrastructure.persistence.TenantRepository;
import com.wjs.rag.infrastructure.storage.S3ObjectStorageService;
import java.io.InputStream;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文档上传：写入 MinIO、落 MySQL、投递 MQ；仅允许操作本租户数据。
 */
@Service
@RequiredArgsConstructor
public class DocumentApplicationService {

    private final DocumentRepository documentRepository;
    private final TenantRepository tenantRepository;
    private final S3ObjectStorageService objectStorageService;
    private final IngestPublisher ingestPublisher;
    private final com.wjs.rag.config.MinioProperties minioProperties;

    @Transactional
    public DocumentUploadResult upload(MultipartFile file, String dept) throws Exception {
        AppPrincipal p = principal();
        TenantEntity tenant = tenantRepository.findById(p.getTenantId()).orElseThrow();

        String docId = DocumentEntity.newId();
        String objectKey = p.getTenantId() + "/" + docId + "/" + file.getOriginalFilename();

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

        ingestPublisher.publish(new IngestMessage(p.getTenantId(), docId, 1, minioProperties.getBucket(), objectKey));
        return new DocumentUploadResult(docId, doc.getStatus().name());
    }

    @Transactional(readOnly = true)
    public List<DocumentEntity> listMine() {
        AppPrincipal p = principal();
        return documentRepository.findByTenant_IdOrderByCreatedAtDesc(p.getTenantId());
    }

    private AppPrincipal principal() {
        Object auth = SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        if (auth instanceof AppPrincipal ap) {
            return ap;
        }
        throw new IllegalStateException("未登录");
    }
}
