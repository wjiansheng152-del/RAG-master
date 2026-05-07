package com.wjs.rag.application.ingest;

import java.io.Serializable;

/**
 * 入库 MQ 消息体：幂等键由 tenantId + documentId + docVersion 组成。
 */
public record IngestMessage(Long tenantId, String documentId, int docVersion, String bucket, String objectKey)
        implements Serializable {}
