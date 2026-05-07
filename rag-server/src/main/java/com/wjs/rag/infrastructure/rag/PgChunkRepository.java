package com.wjs.rag.infrastructure.rag;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pgvector.PGvector;
import com.wjs.rag.application.rag.SearchHitRow;
import com.wjs.rag.config.RagProperties;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL 侧 chunk 写入与混合检索（向量 + 全文），带租户与 dept 元数据过滤。
 */
@Repository
public class PgChunkRepository {

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final RagProperties ragProperties;

    public PgChunkRepository(
            @Qualifier("postgresJdbcTemplate") JdbcTemplate jdbc,
            ObjectMapper objectMapper,
            RagProperties ragProperties) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.ragProperties = ragProperties;
    }

    public void deleteByDoc(long tenantId, UUID docId, int docVersion) {
        jdbc.update(
                "DELETE FROM rag_chunk WHERE tenant_id = ? AND doc_id = ? AND doc_version = ?",
                tenantId,
                docId,
                docVersion);
    }

    public void insertChunk(
            UUID id,
            long tenantId,
            UUID docId,
            int docVersion,
            String content,
            float[] embedding,
            Map<String, Object> metadata)
            throws JsonProcessingException {
        String metaJson = objectMapper.writeValueAsString(metadata);
        jdbc.update(
                """
                INSERT INTO rag_chunk (id, tenant_id, doc_id, doc_version, content, embedding, tsv, metadata)
                VALUES (?, ?, ?, ?, ?, ?, to_tsvector('simple', ?), ?::jsonb)
                """,
                id,
                tenantId,
                docId,
                docVersion,
                content,
                new PGvector(embedding),
                content,
                metaJson);
    }

    public List<SearchHitRow> searchVector(long tenantId, String userDept, float[] query, int limit) {
        PGvector qv = new PGvector(query);
        String sql =
                """
                SELECT id, content, metadata
                FROM rag_chunk
                WHERE tenant_id = ?
                  AND (COALESCE(metadata->>'dept','ALL') = 'ALL' OR metadata->>'dept' = ?)
                ORDER BY embedding <=> ?::vector
                LIMIT ?
                """;
        List<Map<String, Object>> rows =
                jdbc.query(sql, ps -> {
                    ps.setLong(1, tenantId);
                    ps.setString(2, userDept);
                    ps.setObject(3, qv);
                    ps.setInt(4, limit);
                }, chunkRowMapper());
        return withRank(rows);
    }

    public List<SearchHitRow> searchFts(long tenantId, String userDept, String question, int limit) {
        String q = sanitizeTsQuery(question);
        if (q.isBlank()) {
            return List.of();
        }
        String sql =
                """
                SELECT id, content, metadata
                FROM rag_chunk
                WHERE tenant_id = ?
                  AND tsv @@ plainto_tsquery('simple', ?)
                  AND (COALESCE(metadata->>'dept','ALL') = 'ALL' OR metadata->>'dept' = ?)
                ORDER BY ts_rank_cd(tsv, plainto_tsquery('simple', ?)) DESC
                LIMIT ?
                """;
        List<Map<String, Object>> rows =
                jdbc.query(sql, ps -> {
                    ps.setLong(1, tenantId);
                    ps.setString(2, q);
                    ps.setString(3, userDept);
                    ps.setString(4, q);
                    ps.setInt(5, limit);
                }, chunkRowMapper());
        return withRank(rows);
    }

    private RowMapper<Map<String, Object>> chunkRowMapper() {
        return (ResultSet rs, int rowNum) -> {
            Map<String, Object> m = new HashMap<>();
            m.put("id", rs.getObject("id", UUID.class));
            m.put("content", rs.getString("content"));
            m.put("metadata", rs.getString("metadata"));
            return m;
        };
    }

    @SuppressWarnings("unchecked")
    private List<SearchHitRow> withRank(List<Map<String, Object>> rows) {
        List<SearchHitRow> out = new ArrayList<>();
        int r = 1;
        for (Map<String, Object> row : rows) {
            UUID id = (UUID) row.get("id");
            String content = (String) row.get("content");
            Map<String, Object> meta = new HashMap<>();
            String metaStr = (String) row.get("metadata");
            if (metaStr != null) {
                try {
                    meta.putAll(objectMapper.readValue(metaStr, Map.class));
                } catch (JsonProcessingException ignored) {
                }
            }
            out.add(new SearchHitRow(id, content, meta, r++));
        }
        return out;
    }

    private String sanitizeTsQuery(String q) {
        if (q == null) {
            return "";
        }
        return q.replace("'", " ").trim();
    }

    public int getEmbeddingDimension() {
        return ragProperties.getEmbeddingDimension();
    }
}
