-- 检索库：向量 + 全文 + metadata（与架构冻结一致）
CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE rag_chunk (
    id UUID PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    doc_id UUID NOT NULL,
    doc_version INT NOT NULL,
    content TEXT NOT NULL,
    embedding vector(384),
    tsv tsvector,
    metadata JSONB,
    created_at TIMESTAMP NOT NULL DEFAULT now()
);

CREATE INDEX idx_rag_chunk_tenant ON rag_chunk (tenant_id);
CREATE INDEX idx_rag_chunk_doc ON rag_chunk (doc_id, doc_version);
CREATE INDEX idx_rag_chunk_tsv ON rag_chunk USING GIN (tsv);
