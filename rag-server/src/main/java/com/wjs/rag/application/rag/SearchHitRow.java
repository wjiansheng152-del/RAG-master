package com.wjs.rag.application.rag;

import java.util.Map;
import java.util.UUID;

/**
 * 单条检索命中（向量或全文一路），用于 RRF 融合。
 */
public record SearchHitRow(UUID id, String content, Map<String, Object> metadata, int rank) {}
