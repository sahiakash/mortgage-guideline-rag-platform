package com.touchlessautomation.rag.generation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.touchlessautomation.rag.retrieval.QueryEmbeddingService;
import com.touchlessautomation.rag.retrieval.RetrievalRequest;
import com.touchlessautomation.rag.retrieval.RetrievalResponse;
import com.touchlessautomation.rag.retrieval.RetrievalService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RagQueryServiceTest {

    @Test
    void ollamaFailureReturnsControlledComplianceErrorAndAuditId() {
        CapturingAuditLogRepository auditLogRepository = new CapturingAuditLogRepository();
        RagQueryService service = new RagQueryService(
                new StubRetrievalService(),
                new PromptBuilder(),
                new FailingOllamaClient(),
                new GeneratedAnswerValidator(new ObjectMapper()),
                auditLogRepository,
                queryEmbeddingService()
        );

        GroundedAnswerResponse response = service.query(new RagQueryRequest(
                "unsupported question",
                "Fannie_Mae",
                null,
                5,
                true
        ));

        assertThat(response.auditId()).isEqualTo(42L);
        assertThat(response.complianceError()).isEqualTo(GeneratedAnswerValidator.COMPLIANCE_ERROR);
        assertThat(response.answer()).isEqualTo(GeneratedAnswerValidator.COMPLIANCE_ERROR);
        assertThat(auditLogRepository.lastDiagnostics()).isNotNull();
        assertThat(auditLogRepository.lastDiagnostics().generation().status()).isEqualTo("GENERATION_FAILED");
        assertThat(auditLogRepository.lastDiagnostics().generation().failureReason())
                .isEqualTo(GenerationFailureCode.OLLAMA_GENERATION_FAILED.name());
        assertThat(auditLogRepository.lastDiagnostics().retrieval().embeddingProvider()).isEqualTo("sidecar");
        assertThat(auditLogRepository.lastDiagnostics().retrieval().embeddingModel()).isEqualTo("BAAI/bge-m3");
    }

    private static QueryEmbeddingService queryEmbeddingService() {
        return new QueryEmbeddingService();
    }

    private static final class StubRetrievalService extends RetrievalService {
        private StubRetrievalService() {
            super(null, null, null, null);
        }

        @Override
        public RetrievalResponse retrieve(RetrievalRequest request) {
            return GenerationTestFixtures.retrievalResponse();
        }
    }

    private static final class FailingOllamaClient extends OllamaClient {
        private FailingOllamaClient() {
            super(new OllamaProperties());
        }

        @Override
        String generate(String prompt) {
            throw new OllamaGenerationException(GenerationFailureCode.OLLAMA_GENERATION_FAILED, "expected failure");
        }

        @Override
        String modelName() {
            return "gemma4:e2b";
        }
    }

    private static final class CapturingAuditLogRepository extends AuditLogRepository {
        private QueryDiagnostics lastDiagnostics;

        private CapturingAuditLogRepository() {
            super(null, new ObjectMapper());
        }

        @Override
        long insert(
                RagQueryRequest request,
                QueryDiagnostics diagnostics,
                RetrievalResponse retrievalResponse,
                GroundedAnswerResponse response,
                String modelName
        ) {
            this.lastDiagnostics = diagnostics;
            return 42L;
        }

        private QueryDiagnostics lastDiagnostics() {
            return lastDiagnostics;
        }
    }
}
