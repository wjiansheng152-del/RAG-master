package com.wjs.rag.infrastructure.persistence;

import com.wjs.rag.domain.model.ChatSessionDocumentEntity;
import com.wjs.rag.domain.model.ChatSessionDocumentEntity.Pk;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 会话-文档绑定仓储。
 */
public interface ChatSessionDocumentRepository extends JpaRepository<ChatSessionDocumentEntity, Pk> {

    List<ChatSessionDocumentEntity> findBySessionId(String sessionId);

    List<ChatSessionDocumentEntity> findByDocId(String docId);

    void deleteBySessionId(String sessionId);

    /**
     * 查询引用指定文档的会话（含会话标题，用于删除前提示）。
     */
    @Query(
            """
            SELECT csd FROM ChatSessionDocumentEntity csd
            JOIN FETCH csd.session s
            WHERE csd.docId IN :docIds AND s.tenant.id = :tenantId
            """)
    List<ChatSessionDocumentEntity> findByDocIdInAndSessionTenantId(
            @Param("docIds") Collection<String> docIds, @Param("tenantId") Long tenantId);
}
