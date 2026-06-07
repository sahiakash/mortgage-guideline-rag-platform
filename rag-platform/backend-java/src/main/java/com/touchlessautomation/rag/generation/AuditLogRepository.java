package com.touchlessautomation.rag.generation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.touchlessautomation.rag.retrieval.RetrievalResponse;
import org.postgresql.util.PGobject;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;

@Repository
class AuditLogRepository {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    AuditLogRepository(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    long insert(
            RagQueryRequest request,
            QueryDiagnostics diagnostics,
            RetrievalResponse retrievalResponse,
            GroundedAnswerResponse response,
            String modelName
    ) {
        String sql = """
                INSERT INTO mortgage_rag_audit_log (
                    user_query,
                    requested_as_of_date,
                    extracted_metadata,
                    retrieved_child_ids,
                    selected_parent_ids,
                    response,
                    model_name,
                    model_version
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;

        PreparedStatementCreator statementCreator = connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, request.query());
            statement.setDate(2, (Date) null);
            statement.setObject(3, jsonb(toJson(diagnostics)));
            statement.setArray(4, connection.createArrayOf("bigint", childIds(retrievalResponse).toArray(Long[]::new)));
            statement.setArray(5, connection.createArrayOf("bigint", parentIds(retrievalResponse).toArray(Long[]::new)));
            statement.setObject(6, jsonb(toJson(response)));
            statement.setString(7, "ollama");
            statement.setString(8, modelName);
            return statement;
        };

        return executeInsert(statementCreator);
    }

    private long executeInsert(PreparedStatementCreator statementCreator) {
        return jdbcTemplate.execute(statementCreator, statement -> {
            statement.executeUpdate();
            try (var keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
            }
            throw new IllegalStateException("Audit insert did not return an id");
        });
    }

    private List<Long> childIds(RetrievalResponse retrievalResponse) {
        return retrievalResponse.results().stream()
                .map(result -> result.childId())
                .toList();
    }

    private List<Long> parentIds(RetrievalResponse retrievalResponse) {
        return retrievalResponse.results().stream()
                .map(result -> result.parentId())
                .distinct()
                .toList();
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Failed to serialize audit JSON", exception);
        }
    }

    private static PGobject jsonb(String json) {
        try {
            PGobject object = new PGobject();
            object.setType("jsonb");
            object.setValue(json);
            return object;
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to bind jsonb value", exception);
        }
    }
}
