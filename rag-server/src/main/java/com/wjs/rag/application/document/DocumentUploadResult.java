package com.wjs.rag.application.document;

/**
 * 上传接口返回：文档 id 与当前状态（入队后为 PENDING，异步变 INDEXED）。
 */
public record DocumentUploadResult(String documentId, String status, int docVersion) {}
