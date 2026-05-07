package com.wjs.rag.domain.model;

/**
 * 文档索引流水线状态。
 */
public enum DocumentStatus {
    PENDING,
    INDEXING,
    INDEXED,
    FAILED
}
