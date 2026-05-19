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

    /** 删除某文档下所有版本的向量块（文档永久删除时调用）。 */
    public void deleteAllByDoc(long tenantId, UUID docId) {
        jdbc.update("DELETE FROM rag_chunk WHERE tenant_id = ? AND doc_id = ?", tenantId, docId);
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
        return searchVector(tenantId, userDept, null, query, limit);
    }

    public List<SearchHitRow> searchFts(long tenantId, String userDept, String question, int limit) {
        return searchFts(tenantId, userDept, null, question, limit);
    }

    /**
     * 向量检索；{@code docIds} 非空时仅搜索指定文档下的 chunk（会话绑定文档）。
     */
    public List<SearchHitRow> searchVector(
            long tenantId, String userDept, List<UUID> docIds, float[] query, int limit) {
        PGvector qv = new PGvector(query);
        String docClause = buildDocIdInClause(docIds);
        String sql =
                """
                SELECT id, content, metadata
                FROM rag_chunk
                WHERE tenant_id = ?
                  AND (COALESCE(metadata->>'dept','ALL') = 'ALL' OR metadata->>'dept' = ?)
                """
                + docClause
                + """
                ORDER BY embedding <=> ?::vector
                LIMIT ?
                """;
        List<Map<String, Object>> rows =
                jdbc.query(
                        sql,
                        ps -> {
                            int i = 1;
                            ps.setLong(i++, tenantId);
                            ps.setString(i++, userDept);
                            i = bindDocIds(ps, i, docIds);
                            ps.setObject(i++, qv);
                            ps.setInt(i, limit);
                        },
                        chunkRowMapper());
        return withRank(rows);
    }

    /**
     * 全文检索；{@code docIds} 非空时仅搜索指定文档下的 chunk。
     */
    public List<SearchHitRow> searchFts(
            long tenantId, String userDept, List<UUID> docIds, String question, int limit) {
        String q = sanitizeTsQuery(question);
        if (q.isBlank()) {
            return List.of();
        }
        String docClause = buildDocIdInClause(docIds);
        String sql =
                """
                SELECT id, content, metadata
                FROM rag_chunk
                WHERE tenant_id = ?
                  AND tsv @@ plainto_tsquery('simple', ?)
                  AND (COALESCE(metadata->>'dept','ALL') = 'ALL' OR metadata->>'dept' = ?)
                """
                + docClause
                + """
                ORDER BY ts_rank_cd(tsv, plainto_tsquery('simple', ?)) DESC
                LIMIT ?
                """;
        List<Map<String, Object>> rows =
                jdbc.query(
                        sql,
                        ps -> {
                            int i = 1;
                            ps.setLong(i++, tenantId);
                            ps.setString(i++, q);
                            ps.setString(i++, userDept);
                            i = bindDocIds(ps, i, docIds);
                            ps.setString(i++, q);
                            ps.setInt(i, limit);
                        },
                        chunkRowMapper());
        return withRank(rows);
    }

    /** 生成 {@code AND doc_id IN (?,?,...)}；docIds 为空则不追加条件。 */
    private static String buildDocIdInClause(List<UUID> docIds) {
        if (docIds == null || docIds.isEmpty()) {
            return "";
        }
        String placeholders = String.join(",", java.util.Collections.nCopies(docIds.size(), "?"));
        return " AND doc_id IN (" + placeholders + ") ";
    }

    private static int bindDocIds(java.sql.PreparedStatement ps, int startIndex, List<UUID> docIds)
            throws java.sql.SQLException {
        if (docIds == null || docIds.isEmpty()) {
            return startIndex;
        }
        int i = startIndex;
        for (UUID id : docIds) {
            ps.setObject(i++, id);
        }
        return i;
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
