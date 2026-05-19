package com.wjs.rag.infrastructure.persistence;

import com.wjs.rag.domain.model.ChatMessageEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 会话消息仓储。
 */
public interface ChatMessageRepository extends JpaRepository<ChatMessageEntity, String> {

    List<ChatMessageEntity> findBySession_IdOrderByCreatedAtAsc(String sessionId);

    /** 取最近若干条，用于多轮记忆（按时间倒序查再反转）。 */
    List<ChatMessageEntity> findTop20BySession_IdOrderByCreatedAtDesc(String sessionId);
}
