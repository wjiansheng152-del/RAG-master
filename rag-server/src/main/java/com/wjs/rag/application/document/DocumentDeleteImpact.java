package com.wjs.rag.application.document;

import java.util.List;

/**
 * 删除文档前的影响分析：哪些会话仍绑定该文档。
 */
public record DocumentDeleteImpact(String documentId, String filename, List<SessionReference> referencedBySessions) {

    /** 引用该文档的会话摘要。 */
    public record SessionReference(String sessionId, String sessionTitle) {}
}
