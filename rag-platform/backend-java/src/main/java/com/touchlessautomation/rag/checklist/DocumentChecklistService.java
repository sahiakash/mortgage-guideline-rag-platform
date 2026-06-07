package com.touchlessautomation.rag.checklist;

import com.touchlessautomation.rag.generation.ModelMetadata;
import com.touchlessautomation.rag.retrieval.RetrievalRequest;
import com.touchlessautomation.rag.retrieval.RetrievalResponse;
import com.touchlessautomation.rag.retrieval.RetrievalResult;
import com.touchlessautomation.rag.retrieval.RetrievalService;
import com.touchlessautomation.rag.retrieval.RetrievalTuning;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

@Service
public class DocumentChecklistService {

    private static final Logger LOGGER = LoggerFactory.getLogger(DocumentChecklistService.class);
    private static final String AUDIT_QUERY = "DU_XML_DOCUMENT_CHECKLIST";

    private final DuXmlParser duXmlParser;
    private final DocumentTriggerBuilder triggerBuilder;
    private final RetrievalService retrievalService;
    private final ChecklistPromptBuilder promptBuilder;
    private final ChecklistModelClient checklistModelClient;
    private final ChecklistAnswerValidator validator;
    private final ChecklistAuditLogRepository auditLogRepository;
    private final ChecklistProperties checklistProperties;

    DocumentChecklistService(
            DuXmlParser duXmlParser,
            DocumentTriggerBuilder triggerBuilder,
            RetrievalService retrievalService,
            ChecklistPromptBuilder promptBuilder,
            ChecklistModelClient checklistModelClient,
            ChecklistAnswerValidator validator,
            ChecklistAuditLogRepository auditLogRepository,
            ChecklistProperties checklistProperties
    ) {
        this.duXmlParser = duXmlParser;
        this.triggerBuilder = triggerBuilder;
        this.retrievalService = retrievalService;
        this.promptBuilder = promptBuilder;
        this.checklistModelClient = checklistModelClient;
        this.validator = validator;
        this.auditLogRepository = auditLogRepository;
        this.checklistProperties = checklistProperties;
    }

    public DocumentChecklistResponse generateChecklist(
            MultipartFile file,
            String agency,
            boolean currentOnly,
            int topK
    ) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("file is required");
        }

        LoanProfile profile = parseProfile(file);
        List<DocumentTrigger> triggers = triggerBuilder.build(profile);
        List<String> warnings = buildWarnings(profile);

        TriggerRetrievalOutcome retrievalOutcome = retrieveForTriggers(triggers, agency, currentOnly, topK);
        RetrievalResponse mergedRetrieval = retrievalOutcome.mergedRetrieval();

        List<RequiredDocument> requiredDocuments = List.of();
        String failureReason = null;

        if (mergedRetrieval.results().isEmpty()) {
            failureReason = "Retrieval returned no candidate chunks for checklist triggers";
            warnings = appendWarning(warnings,
                    "No Selling Guide evidence was retrieved for the parsed loan scenario.");
        } else {
            try {
                String prompt = promptBuilder.build(
                        profile,
                        triggers,
                        mergedRetrieval,
                        checklistProperties.contextCharactersPerChunk()
                );
                String rawModelOutput = checklistModelClient.generate(prompt);
                requiredDocuments = validator.validate(rawModelOutput, mergedRetrieval, profile);
                if (requiredDocuments.isEmpty()) {
                    warnings = appendWarning(warnings,
                            "Model did not return any grounded checklist items for the retrieved evidence.");
                }
            } catch (ChecklistValidationException exception) {
                failureReason = exception.getMessage();
                warnings = appendWarning(warnings, "Checklist validation failed: " + exception.getMessage());
                LOGGER.warn("Document checklist validation failed: {}", exception.getMessage());
            } catch (RuntimeException exception) {
                failureReason = exception.getMessage();
                warnings = appendWarning(warnings, "Checklist generation failed: " + exception.getMessage());
                LOGGER.warn("Document checklist generation failed: {}", exception.getMessage());
            }
        }

        ModelMetadata model = new ModelMetadata("ollama", checklistModelClient.modelName());
        DocumentChecklistResponse response = new DocumentChecklistResponse(
                null,
                profile.toSummary(),
                requiredDocuments,
                warnings,
                model
        );

        ChecklistAuditMetadata auditMetadata = new ChecklistAuditMetadata(
                profile,
                triggers,
                retrievalOutcome.triggerDiagnostics(),
                mergedRetrieval,
                warnings,
                failureReason
        );

        long auditId = auditLogRepository.insert(
                AUDIT_QUERY,
                auditMetadata,
                mergedRetrieval,
                response,
                checklistModelClient.modelName()
        );

        return response.withAuditId(auditId);
    }

    private LoanProfile parseProfile(MultipartFile file) {
        try (InputStream inputStream = file.getInputStream()) {
            return duXmlParser.parse(inputStream);
        } catch (IOException exception) {
            throw new IllegalArgumentException("Failed to read uploaded XML file", exception);
        }
    }

    private static List<String> buildWarnings(LoanProfile profile) {
        List<String> warnings = new ArrayList<>();
        warnings.add(
                "Checklist is guideline-derived from DU XML input and must be reconciled against official DU Findings and lender overlays."
        );
        if (!profile.isConventional()) {
            warnings.add(
                    "Government loan documentation rules may require dedicated FHA/VA guide ingestion for full accuracy."
            );
        }
        return warnings;
    }

    private static List<String> appendWarning(List<String> warnings, String warning) {
        List<String> updated = new ArrayList<>(warnings);
        updated.add(warning);
        return List.copyOf(updated);
    }

    private TriggerRetrievalOutcome retrieveForTriggers(
            List<DocumentTrigger> triggers,
            String agency,
            boolean currentOnly,
            int topK
    ) {
        Map<Long, RetrievalResult> mergedByChildId = new LinkedHashMap<>();
        Map<String, TriggerRetrievalDiagnostic> diagnostics = new LinkedHashMap<>();
        RerankerMetadataHolder reranker = new RerankerMetadataHolder();
        List<TriggerRetrievalResult> retrievalResults = retrieveTriggersInParallel(triggers, agency, currentOnly, topK);

        for (TriggerRetrievalResult triggerResult : retrievalResults) {
            DocumentTrigger trigger = triggerResult.trigger();
            RetrievalResponse response = triggerResult.response();
            reranker.capture(response);
            diagnostics.put(trigger.category() + ":" + trigger.topic(), new TriggerRetrievalDiagnostic(
                    trigger.category(),
                    trigger.topic(),
                    trigger.retrievalQuery(),
                    response.results().size()
            ));

            for (RetrievalResult result : response.results()) {
                if (mergedByChildId.size() >= checklistProperties.maxEvidenceChunks()) {
                    break;
                }
                mergedByChildId.putIfAbsent(result.childId(), result);
            }
        }

        RetrievalResponse mergedRetrieval = new RetrievalResponse(
                AUDIT_QUERY,
                agency == null || agency.isBlank() ? "Fannie_Mae" : agency,
                topK,
                currentOnly,
                reranker.reranker(),
                List.copyOf(mergedByChildId.values()),
                mergedByChildId.size(),
                mergedByChildId.size()
        );

        return new TriggerRetrievalOutcome(mergedRetrieval, diagnostics);
    }

    private List<TriggerRetrievalResult> retrieveTriggersInParallel(
            List<DocumentTrigger> triggers,
            String agency,
            boolean currentOnly,
            int topK
    ) {
        int parallelism = Math.max(
                1,
                Math.min(checklistProperties.maxParallelRetrievals(), Math.max(1, triggers.size()))
        );
        RetrievalTuning tuning = new RetrievalTuning(
                checklistProperties.retrievalCandidatePoolSize(),
                checklistProperties.rerankerCandidatePoolSize()
        );
        ExecutorService executor = Executors.newFixedThreadPool(parallelism);
        try {
            List<Callable<TriggerRetrievalResult>> tasks = triggers.stream()
                    .map(trigger -> (Callable<TriggerRetrievalResult>) () -> {
                        RetrievalResponse response = retrievalService.retrieve(new RetrievalRequest(
                                trigger.retrievalQuery(),
                                agency,
                                null,
                                topK,
                                currentOnly
                        ), tuning);
                        return new TriggerRetrievalResult(trigger, response);
                    })
                    .toList();
            List<Future<TriggerRetrievalResult>> futures = executor.invokeAll(tasks);
            List<TriggerRetrievalResult> results = new ArrayList<>();
            for (Future<TriggerRetrievalResult> future : futures) {
                try {
                    results.add(future.get());
                } catch (ExecutionException exception) {
                    throw new IllegalStateException("Checklist trigger retrieval failed", exception.getCause());
                }
            }
            return results;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Checklist trigger retrieval was interrupted", exception);
        } finally {
            executor.shutdown();
        }
    }

    private record TriggerRetrievalOutcome(
            RetrievalResponse mergedRetrieval,
            Map<String, TriggerRetrievalDiagnostic> triggerDiagnostics
    ) {
    }

    private record TriggerRetrievalResult(
            DocumentTrigger trigger,
            RetrievalResponse response
    ) {
    }

    private static final class RerankerMetadataHolder {
        private com.touchlessautomation.rag.retrieval.RerankerMetadata reranker;

        void capture(RetrievalResponse response) {
            if (response.reranker() != null) {
                reranker = response.reranker();
            }
        }

        com.touchlessautomation.rag.retrieval.RerankerMetadata reranker() {
            return reranker;
        }
    }
}
