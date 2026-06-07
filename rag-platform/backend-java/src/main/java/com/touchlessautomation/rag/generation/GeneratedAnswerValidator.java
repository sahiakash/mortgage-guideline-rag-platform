package com.touchlessautomation.rag.generation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.touchlessautomation.rag.retrieval.RetrievalResponse;
import com.touchlessautomation.rag.retrieval.RetrievalResult;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Component
class GeneratedAnswerValidator {

    static final String COMPLIANCE_ERROR = "COMPLIANCE ERROR: Scenario parameters not covered within guidelines.";
    private static final Set<String> CONFIDENCE_VALUES = Set.of("high", "medium", "low");
    private static final int MAX_REPAIRED_SOURCE_LENGTH = 300;
    private static final int MIN_REPAIR_OVERLAP = 3;
    private static final Set<String> STOP_WORDS = Set.of(
            "a", "an", "and", "are", "as", "at", "be", "by", "for", "from", "if", "in", "is", "it",
            "of", "on", "or", "that", "the", "their", "this", "to", "with"
    );

    private final ObjectMapper objectMapper;

    GeneratedAnswerValidator(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    GroundedAnswerResponse validate(String rawModelOutput, RetrievalResponse retrievalResponse, String modelName) {
        GeneratedAnswer answer = parse(rawModelOutput);
        validateRequiredFields(answer);

        if (COMPLIANCE_ERROR.equals(answer.complianceError())) {
            return GroundedAnswerResponse.complianceError(modelName);
        }

        List<Citation> citations = validateAndNormalizeCitations(answer, retrievalResponse);

        return new GroundedAnswerResponse(
                null,
                answer.answer(),
                answer.decisionBasis(),
                citations,
                answer.confidence().toLowerCase(Locale.ROOT),
                null,
                new ModelMetadata("ollama", modelName)
        );
    }

    private GeneratedAnswer parse(String rawModelOutput) {
        String json = extractJson(rawModelOutput);
        try {
            return objectMapper.readValue(json, GeneratedAnswer.class);
        } catch (JsonProcessingException exception) {
            throw new GeneratedAnswerValidationException(
                    GenerationFailureCode.MALFORMED_JSON,
                    "Model output was not valid JSON",
                    exception
            );
        }
    }

    private static String extractJson(String rawModelOutput) {
        if (rawModelOutput == null) {
            throw new GeneratedAnswerValidationException(GenerationFailureCode.EMPTY_OUTPUT, "Model output was empty");
        }
        int start = rawModelOutput.indexOf('{');
        int end = rawModelOutput.lastIndexOf('}');
        if (start < 0 || end < start) {
            throw new GeneratedAnswerValidationException(
                    GenerationFailureCode.MISSING_JSON_OBJECT,
                    "Model output did not contain a JSON object"
            );
        }
        return rawModelOutput.substring(start, end + 1);
    }

    private static void validateRequiredFields(GeneratedAnswer answer) {
        if (answer.answer() == null || answer.answer().isBlank()) {
            throw new GeneratedAnswerValidationException(
                    GenerationFailureCode.MISSING_ANSWER,
                    "Generated answer is missing answer"
            );
        }
        if (answer.confidence() == null || !CONFIDENCE_VALUES.contains(answer.confidence().toLowerCase(Locale.ROOT))) {
            throw new GeneratedAnswerValidationException(
                    GenerationFailureCode.UNSUPPORTED_CONFIDENCE,
                    "Generated answer has unsupported confidence"
            );
        }
        if (COMPLIANCE_ERROR.equals(answer.complianceError())) {
            return;
        }
        if (answer.decisionBasis() == null || answer.decisionBasis().isEmpty()) {
            throw new GeneratedAnswerValidationException(
                    GenerationFailureCode.MISSING_DECISION_BASIS,
                    "Generated answer is missing decision_basis"
            );
        }
        if (answer.citations() == null || answer.citations().isEmpty()) {
            throw new GeneratedAnswerValidationException(
                    GenerationFailureCode.MISSING_CITATIONS,
                    "Generated answer is missing citations"
            );
        }
    }

    private static List<Citation> validateAndNormalizeCitations(GeneratedAnswer answer, RetrievalResponse retrievalResponse) {
        Map<String, List<RetrievalResult>> resultsBySection = retrievalResponse.results().stream()
                .collect(Collectors.groupingBy(RetrievalResult::sectionId));

        return answer.citations().stream()
                .map(citation -> validateAndNormalizeCitation(citation, resultsBySection))
                .toList();
    }

    private static Citation validateAndNormalizeCitation(
            GeneratedCitation citation,
            Map<String, List<RetrievalResult>> resultsBySection
    ) {
        if (citation.sectionId() == null || !resultsBySection.containsKey(citation.sectionId())) {
            throw new GeneratedAnswerValidationException(
                    GenerationFailureCode.CITATION_SECTION_NOT_RETRIEVED,
                    "Citation section_id was not selected by retrieval"
            );
        }
        if (citation.sourceText() == null || citation.sourceText().isBlank()) {
            throw new GeneratedAnswerValidationException(
                    GenerationFailureCode.CITATION_SOURCE_TEXT_REQUIRED,
                    "Citation source_text is required"
            );
        }

        List<RetrievalResult> sectionResults = resultsBySection.get(citation.sectionId());
        String sectionContext = sectionResults.stream()
                .map(result -> (result.childText() == null ? "" : result.childText()) + "\n"
                        + (result.parentText() == null ? "" : result.parentText()))
                .collect(Collectors.joining("\n"));

        String sourceText = exactSourceText(citation.sourceText(), sectionContext)
                .or(() -> repairSourceText(citation.sourceText(), sectionContext))
                .orElseThrow(() -> new GeneratedAnswerValidationException(
                        GenerationFailureCode.CITATION_NOT_IN_CONTEXT,
                        "Citation source_text was not present in selected context"
                ));

        return new Citation(
                citation.agency(),
                citation.sectionId(),
                citation.guidelineVersion(),
                sourceText
        );
    }

    private static Optional<String> exactSourceText(String sourceText, String context) {
        String normalizedSource = normalize(sourceText);
        if (normalize(context).contains(normalizedSource)) {
            return Optional.of(sourceText.trim());
        }
        return Optional.empty();
    }

    private static Optional<String> repairSourceText(String sourceText, String context) {
        Set<String> sourceTokens = significantTokens(sourceText);
        if (sourceTokens.isEmpty()) {
            return Optional.empty();
        }

        Candidate bestCandidate = Arrays.stream(context.split("\\R"))
                .map(String::trim)
                .filter(line -> !line.isBlank())
                .map(line -> candidateFor(line, sourceTokens))
                .filter(candidate -> candidate.overlap() >= MIN_REPAIR_OVERLAP)
                .max(Candidate::compareTo)
                .orElse(null);

        if (bestCandidate == null) {
            return Optional.empty();
        }

        return Optional.of(limitSourceText(bestCandidate.text()));
    }

    private static Candidate candidateFor(String text, Set<String> sourceTokens) {
        Set<String> candidateTokens = significantTokens(text);
        long overlap = sourceTokens.stream()
                .filter(candidateTokens::contains)
                .count();
        return new Candidate(text, overlap, candidateTokens.size());
    }

    private static String limitSourceText(String text) {
        if (text.length() <= MAX_REPAIRED_SOURCE_LENGTH) {
            return text;
        }
        int end = Math.min(text.length(), MAX_REPAIRED_SOURCE_LENGTH);
        int lastSpace = text.lastIndexOf(' ', end);
        if (lastSpace > MAX_REPAIRED_SOURCE_LENGTH / 2) {
            return text.substring(0, lastSpace).trim();
        }
        return text.substring(0, end).trim();
    }

    private static Set<String> significantTokens(String value) {
        Set<String> tokens = new LinkedHashSet<>();
        for (String token : normalize(value).split("[^a-z0-9]+")) {
            if (token.length() >= 3 && !STOP_WORDS.contains(token)) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    private static String normalize(String value) {
        return value == null
                ? ""
                : value.toLowerCase(Locale.ROOT)
                .replace('ﬁ', 'f')
                .replace('ﬂ', 'f')
                .replaceAll("\\s+", " ")
                .trim();
    }

    private record Candidate(String text, long overlap, int tokenCount) implements Comparable<Candidate> {
        @Override
        public int compareTo(Candidate other) {
            int overlapComparison = Long.compare(overlap, other.overlap);
            if (overlapComparison != 0) {
                return overlapComparison;
            }
            return Integer.compare(other.tokenCount, tokenCount);
        }
    }
}
