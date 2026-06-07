package com.touchlessautomation.rag.generation;

import com.touchlessautomation.rag.retrieval.QueryEmbeddingService;
import com.touchlessautomation.rag.retrieval.RetrievalResponse;
import com.touchlessautomation.rag.retrieval.RetrievalService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
class RagQueryService {

    private static final Logger LOGGER = LoggerFactory.getLogger(RagQueryService.class);

    private final RetrievalService retrievalService;
    private final PromptBuilder promptBuilder;
    private final OllamaClient ollamaClient;
    private final GeneratedAnswerValidator validator;
    private final AuditLogRepository auditLogRepository;
    private final QueryEmbeddingService queryEmbeddingService;

    RagQueryService(
            RetrievalService retrievalService,
            PromptBuilder promptBuilder,
            OllamaClient ollamaClient,
            GeneratedAnswerValidator validator,
            AuditLogRepository auditLogRepository,
            QueryEmbeddingService queryEmbeddingService
    ) {
        this.retrievalService = retrievalService;
        this.promptBuilder = promptBuilder;
        this.ollamaClient = ollamaClient;
        this.validator = validator;
        this.auditLogRepository = auditLogRepository;
        this.queryEmbeddingService = queryEmbeddingService;
    }

    GroundedAnswerResponse query(RagQueryRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("request body is required");
        }

        RetrievalResponse retrievalResponse = retrievalService.retrieve(request.toRetrievalRequest());
        QueryOutcome outcome = generateResponse(request, retrievalResponse);
        long auditId = auditLogRepository.insert(
                request,
                outcome.diagnostics(),
                retrievalResponse,
                outcome.response(),
                ollamaClient.modelName()
        );
        return outcome.response().withAuditId(auditId);
    }

    private QueryOutcome generateResponse(RagQueryRequest request, RetrievalResponse retrievalResponse) {
        QueryDiagnostics.RetrievalDiagnostics retrievalDiagnostics = retrievalDiagnostics(retrievalResponse);

        if (retrievalResponse.results().isEmpty()) {
            GroundedAnswerResponse response = GroundedAnswerResponse.complianceError(ollamaClient.modelName());
            return new QueryOutcome(
                    response,
                    QueryDiagnostics.failure(
                            request.agency(),
                            request.sectionId(),
                            request.topK(),
                            request.currentOnly(),
                            retrievalDiagnostics,
                            retrievalResponse.reranker(),
                            "NO_RESULTS",
                            GenerationFailureCode.NO_RETRIEVAL_RESULTS,
                            "Retrieval returned no candidate chunks"
                    )
            );
        }

        try {
            String prompt = promptBuilder.build(request, retrievalResponse);
            String rawModelOutput = ollamaClient.generate(prompt);
            GroundedAnswerResponse response = validator.validate(
                    rawModelOutput,
                    retrievalResponse,
                    ollamaClient.modelName()
            );
            return new QueryOutcome(
                    response,
                    QueryDiagnostics.success(
                            request.agency(),
                            request.sectionId(),
                            request.topK(),
                            request.currentOnly(),
                            retrievalDiagnostics,
                            retrievalResponse.reranker()
                    )
            );
        } catch (OllamaGenerationException exception) {
            LOGGER.warn("Returning controlled compliance response after generation failure: {}", exception.getMessage());
            return failureOutcome(
                    request,
                    retrievalResponse,
                    retrievalDiagnostics,
                    "GENERATION_FAILED",
                    exception.failureCode(),
                    exception.getMessage()
            );
        } catch (GeneratedAnswerValidationException exception) {
            LOGGER.warn("Returning controlled compliance response after validation failure: {}", exception.getMessage());
            return failureOutcome(
                    request,
                    retrievalResponse,
                    retrievalDiagnostics,
                    "VALIDATION_FAILED",
                    exception.failureCode(),
                    exception.getMessage()
            );
        }
    }

    private QueryOutcome failureOutcome(
            RagQueryRequest request,
            RetrievalResponse retrievalResponse,
            QueryDiagnostics.RetrievalDiagnostics retrievalDiagnostics,
            String status,
            GenerationFailureCode failureCode,
            String detail
    ) {
        return new QueryOutcome(
                GroundedAnswerResponse.complianceError(ollamaClient.modelName()),
                QueryDiagnostics.failure(
                        request.agency(),
                        request.sectionId(),
                        request.topK(),
                        request.currentOnly(),
                        retrievalDiagnostics,
                        retrievalResponse.reranker(),
                        status,
                        failureCode,
                        detail
                )
        );
    }

    private QueryDiagnostics.RetrievalDiagnostics retrievalDiagnostics(RetrievalResponse retrievalResponse) {
        return new QueryDiagnostics.RetrievalDiagnostics(
                retrievalResponse.fusedCandidateCount(),
                retrievalResponse.rerankPoolSize(),
                retrievalResponse.results().size(),
                queryEmbeddingService.providerName(),
                queryEmbeddingService.modelName()
        );
    }

    private record QueryOutcome(
            GroundedAnswerResponse response,
            QueryDiagnostics diagnostics
    ) {
    }
}
