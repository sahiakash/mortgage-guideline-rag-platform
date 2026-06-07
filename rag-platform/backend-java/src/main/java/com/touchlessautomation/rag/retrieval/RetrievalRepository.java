package com.touchlessautomation.rag.retrieval;

import org.postgresql.util.PGobject;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Repository
class RetrievalRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    RetrievalRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    List<RetrievalCandidate> vectorSearch(
            NormalizedRetrievalRequest request,
            String queryEmbedding,
            int candidateLimit
    ) {
        String sql = """
                SELECT
                    c.id,
                    c.parent_id,
                    c.section_id,
                    c.table_id,
                    c.child_text,
                    c.agency,
                    c.guideline_version,
                    c.is_current,
                    c.embedding <=> :queryEmbedding AS vector_distance
                FROM mortgage_child_chunks c
                WHERE c.embedding IS NOT NULL
                  AND c.agency = :agency
                """
                + sectionFilterClause(request)
                + currentOnlyFilterClause(request)
                + orderAndLimitClause("ORDER BY c.embedding <=> :queryEmbedding");

        MapSqlParameterSource parameters = baseParameters(request)
                .addValue("queryEmbedding", toPgVector(queryEmbedding))
                .addValue("limit", candidateLimit);

        return jdbcTemplate.query(sql, parameters, (rs, rowNum) -> {
            double vectorDistance = rs.getDouble("vector_distance");
            double vectorScore = 1.0 / (1.0 + vectorDistance);
            return new RetrievalCandidate(
                    rs.getLong("id"),
                    rs.getLong("parent_id"),
                    rs.getString("section_id"),
                    rs.getString("table_id"),
                    rs.getString("child_text"),
                    rs.getString("agency"),
                    rs.getString("guideline_version"),
                    rs.getBoolean("is_current"),
                    vectorScore,
                    0.0
            );
        });
    }

    List<RetrievalCandidate> fullTextSearch(NormalizedRetrievalRequest request, int candidateLimit) {
        String sql = """
                SELECT
                    c.id,
                    c.parent_id,
                    c.section_id,
                    c.table_id,
                    c.child_text,
                    c.agency,
                    c.guideline_version,
                    c.is_current,
                    ts_rank_cd(c.search_text, websearch_to_tsquery('english', :query)) AS text_score
                FROM mortgage_child_chunks c
                WHERE c.search_text @@ websearch_to_tsquery('english', :query)
                  AND c.agency = :agency
                """
                + sectionFilterClause(request)
                + currentOnlyFilterClause(request)
                + orderAndLimitClause("ORDER BY text_score DESC");

        MapSqlParameterSource parameters = baseParameters(request)
                .addValue("query", request.query())
                .addValue("limit", candidateLimit);

        return jdbcTemplate.query(sql, parameters, (rs, rowNum) -> new RetrievalCandidate(
                rs.getLong("id"),
                rs.getLong("parent_id"),
                rs.getString("section_id"),
                rs.getString("table_id"),
                rs.getString("child_text"),
                rs.getString("agency"),
                rs.getString("guideline_version"),
                rs.getBoolean("is_current"),
                0.0,
                rs.getDouble("text_score")
        ));
    }

    Map<Long, ParentContext> parentContexts(Collection<Long> parentIds) {
        if (parentIds.isEmpty()) {
            return Map.of();
        }

        String sql = """
                SELECT id, full_text
                FROM mortgage_parent_chunks
                WHERE id IN (:parentIds)
                """;

        MapSqlParameterSource parameters = new MapSqlParameterSource("parentIds", parentIds);
        return jdbcTemplate.query(sql, parameters, (rs, rowNum) -> new ParentContext(
                rs.getLong("id"),
                rs.getString("full_text")
        )).stream().collect(Collectors.toMap(ParentContext::parentId, Function.identity()));
    }

    private MapSqlParameterSource baseParameters(NormalizedRetrievalRequest request) {
        MapSqlParameterSource parameters = new MapSqlParameterSource("agency", request.agency());
        if (request.sectionId() != null) {
            parameters.addValue("sectionId", request.sectionId());
        }
        return parameters;
    }

    private static String sectionFilterClause(NormalizedRetrievalRequest request) {
        return request.sectionId() == null ? "" : " AND c.section_id = :sectionId";
    }

    private static String currentOnlyFilterClause(NormalizedRetrievalRequest request) {
        return request.currentOnly() ? " AND c.is_current = true" : "";
    }

    private static String orderAndLimitClause(String orderByClause) {
        return "\n" + orderByClause + "\nLIMIT :limit\n";
    }

    private static PGobject toPgVector(String vectorLiteral) {
        try {
            PGobject vector = new PGobject();
            vector.setType("vector");
            vector.setValue(vectorLiteral);
            return vector;
        } catch (SQLException exception) {
            throw new IllegalStateException("Failed to bind pgvector query embedding", exception);
        }
    }
}
