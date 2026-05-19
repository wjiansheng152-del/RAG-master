package com.wjs.rag.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.io.Serializable;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 会话与文档的多对多绑定：检索时仅查询这些 doc_id 下的 chunk。
 */
@Entity
@Table(name = "chat_session_document")
@IdClass(ChatSessionDocumentEntity.Pk.class)
@Getter
@Setter
@NoArgsConstructor
public class ChatSessionDocumentEntity {

    @Id
    @Column(name = "session_id", length = 36, columnDefinition = "CHAR(36)")
    private String sessionId;

    @Id
    @Column(name = "doc_id", length = 36, columnDefinition = "CHAR(36)")
    private String docId;

    @Column(name = "doc_version", nullable = false)
    private int docVersion = 1;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id", insertable = false, updatable = false)
    private ChatSessionEntity session;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "doc_id", insertable = false, updatable = false)
    private DocumentEntity document;

    /**
     * 复合主键。
     */
    public record Pk(String sessionId, String docId) implements Serializable {}
}
