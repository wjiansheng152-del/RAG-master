-- 对话会话：绑定文档范围、多轮消息历史（第一期）
CREATE TABLE chat_session (
    id CHAR(36) NOT NULL,
    tenant_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    title VARCHAR(256) NOT NULL DEFAULT '新对话',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT fk_chat_session_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT fk_chat_session_user FOREIGN KEY (user_id) REFERENCES app_user (id)
);

CREATE INDEX idx_chat_session_user ON chat_session (tenant_id, user_id, updated_at);

-- 会话绑定的知识库文档（仅从这些文档的 chunk 检索）
CREATE TABLE chat_session_document (
    session_id CHAR(36) NOT NULL,
    doc_id CHAR(36) NOT NULL,
    doc_version INT NOT NULL DEFAULT 1,
    PRIMARY KEY (session_id, doc_id),
    CONSTRAINT fk_csd_session FOREIGN KEY (session_id) REFERENCES chat_session (id) ON DELETE CASCADE,
    CONSTRAINT fk_csd_document FOREIGN KEY (doc_id) REFERENCES document (id)
);

-- 会话内消息（用户 / 助手）
CREATE TABLE chat_message (
    id CHAR(36) NOT NULL,
    session_id CHAR(36) NOT NULL,
    role VARCHAR(16) NOT NULL,
    content TEXT NOT NULL,
    citations_json JSON NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT fk_chat_message_session FOREIGN KEY (session_id) REFERENCES chat_session (id) ON DELETE CASCADE
);

CREATE INDEX idx_chat_message_session ON chat_message (session_id, created_at);
