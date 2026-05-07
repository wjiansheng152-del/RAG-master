-- 业务库：租户、用户、文档元数据（与架构冻结一致：MySQL 存业务）
CREATE TABLE tenant (
    id BIGINT NOT NULL AUTO_INCREMENT,
    code VARCHAR(64) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_code (code)
);

CREATE TABLE app_user (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tenant_id BIGINT NOT NULL,
    username VARCHAR(64) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    -- 最小 ABAC：部门标签；ALL 表示不限制读者部门
    dept VARCHAR(64) NOT NULL DEFAULT 'ALL',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_username (tenant_id, username),
    CONSTRAINT fk_app_user_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id)
);

CREATE TABLE document (
    id CHAR(36) NOT NULL,
    tenant_id BIGINT NOT NULL,
    filename VARCHAR(512) NOT NULL,
    bucket VARCHAR(128) NOT NULL,
    object_key VARCHAR(1024) NOT NULL,
    doc_version INT NOT NULL DEFAULT 1,
    status VARCHAR(32) NOT NULL,
    dept VARCHAR(64) NOT NULL DEFAULT 'ALL',
    content_type VARCHAR(128),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT fk_document_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id)
);

CREATE INDEX idx_document_tenant ON document (tenant_id);
CREATE INDEX idx_document_status ON document (status);
