package com.wjs.rag.infrastructure.persistence;

import com.wjs.rag.domain.model.ChatSessionEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 会话仓储。
 */
public interface ChatSessionRepository extends JpaRepository<ChatSessionEntity, String> {

    List<ChatSessionEntity> findByTenant_IdAndUser_IdOrderByUpdatedAtDesc(Long tenantId, Long userId);
}
