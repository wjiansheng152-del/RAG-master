package com.wjs.rag.domain.model;

/**
 * 文档索引流水线状态。
 */
public enum DocumentStatus {
    PENDING,
    INDEXING,
    INDEXED,
    FAILED,
    /** 已从对象存储与向量库清除，保留元数据供会话引用提示。 */
    DELETED
}
