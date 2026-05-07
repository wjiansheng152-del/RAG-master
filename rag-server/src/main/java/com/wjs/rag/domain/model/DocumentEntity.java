package com.wjs.rag.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 文档元数据：对象存储位置、版本、状态、ABAC 部门标签。
 */
@Entity
@Table(name = "document")
@Getter
@Setter
@NoArgsConstructor
public class DocumentEntity {

    /** 与 Flyway {@code V1__init.sql} 中 {@code CHAR(36)} 一致，避免 ddl-auto=validate 时报类型不匹配。 */
    @Id
    @Column(length = 36, columnDefinition = "CHAR(36)")
    private String id;

    /** 入库消费时需读取 tenantId，v0 使用 EAGER 避免无会话懒加载异常。 */
    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "tenant_id")
    private TenantEntity tenant;

    @Column(nullable = false, length = 512)
    private String filename;

    @Column(nullable = false, length = 128)
    private String bucket;

    @Column(name = "object_key", nullable = false, length = 1024)
    private String objectKey;

    @Column(name = "doc_version", nullable = false)
    private int docVersion = 1;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private DocumentStatus status = DocumentStatus.PENDING;

    /** 文档级 ABAC：ALL 表示任意部门可读；否则仅同部门用户可见 */
    @Column(nullable = false, length = 64)
    private String dept = "ALL";

    @Column(name = "content_type", length = 128)
    private String contentType;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public static String newId() {
        return UUID.randomUUID().toString();
    }
}
