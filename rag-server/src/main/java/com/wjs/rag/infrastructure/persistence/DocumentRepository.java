package com.wjs.rag.infrastructure.persistence;

import com.wjs.rag.domain.model.DocumentEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DocumentRepository extends JpaRepository<DocumentEntity, String> {

    List<DocumentEntity> findByTenant_IdOrderByCreatedAtDesc(Long tenantId);
}
