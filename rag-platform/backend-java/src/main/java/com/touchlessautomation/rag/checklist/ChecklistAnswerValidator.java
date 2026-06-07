package com.touchlessautomation.rag.checklist;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.touchlessautomation.rag.generation.Citation;
import com.touchlessautomation.rag.retrieval.RetrievalResponse;
import com.touchlessautomation.rag.retrieval.RetrievalResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Component
class ChecklistAnswerValidator {

    private static final Logger LOGGER = LoggerFactory.getLogger(ChecklistAnswerValidator.class);

    static final String COMPLIANCE_ERROR = "COMPLIANCE ERROR: Scenario parameters not covered within guidelines.";
    private static final Set<String> CONFIDENCE_VALUES = Set.of("high", "medium", "low");
    private static final Set<String> CATEGORY_VALUES = Set.of(
            "Income", "Assets", "Property", "Refinance", "Liabilities", "Compliance", "Other"
    );
    private static final int MAX_REPAIRED_SOURCE_LENGTH = 300;
    private static final int MIN_REPAIR_OVERLAP = 3;
    private static final Set<String> STOP_WORDS = Set.of(
            "a", "an", "and", "are", "as", "at", "be", "by", "for", "from", "if", "in", "is", "it",
            "of", "on", "or", "that", "the", "their", "this", "to", "with"
    );

    private final ObjectMapper objectMapper;

    ChecklistAnswerValidator(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    List<RequiredDocument> validate(String rawModelOutput, RetrievalResponse retrievalResponse, LoanProfile profile) {
        GeneratedChecklistAnswer answer = parse(rawModelOutput);

        if (COMPLIANCE_ERROR.equals(answer.complianceError())) {
            return List.of();
        }

        if (answer.requiredDocuments() == null || answer.requiredDocuments().isEmpty()) {
            throw new ChecklistValidationException("Checklist response did not include required_documents");
        }

        Map<String, List<RetrievalResult>> resultsBySection = retrievalResponse.results().stream()
                .collect(Collectors.groupingBy(RetrievalResult::sectionId));

        List<RequiredDocument> validated = new ArrayList<>();
        for (GeneratedChecklistItem item : answer.requiredDocuments()) {
            try {
                validated.add(validateItem(item, resultsBySection, profile));
            } catch (ChecklistValidationException exception) {
                LOGGER.warn("Skipping checklist item without valid grounding: {} ({})",
                        item.documentName(), exception.getMessage());
            }
        }

        return List.copyOf(validated);
    }

    private GeneratedChecklistAnswer parse(String rawModelOutput) {
        String json = extractJson(rawModelOutput);
        try {
            return objectMapper.readValue(json, GeneratedChecklistAnswer.class);
        } catch (JsonProcessingException exception) {
            throw new ChecklistValidationException("Model output was not valid JSON", exception);
        }
    }

    private static String extractJson(String rawModelOutput) {
        if (rawModelOutput == null || rawModelOutput.isBlank()) {
            throw new ChecklistValidationException("Model output was empty");
        }
        int start = rawModelOutput.indexOf('{');
        int end = rawModelOutput.lastIndexOf('}');
        if (start < 0 || end < start) {
            throw new ChecklistValidationException("Model output did not contain a JSON object");
        }
        return rawModelOutput.substring(start, end + 1);
    }

    private RequiredDocument validateItem(
            GeneratedChecklistItem item,
            Map<String, List<RetrievalResult>> resultsBySection,
            LoanProfile profile
    ) {
        if (item.documentName() == null || item.documentName().isBlank()) {
            throw new ChecklistValidationException("Missing document_name");
        }
        if (item.category() == null || !CATEGORY_VALUES.contains(item.category())) {
            throw new ChecklistValidationException("Unsupported category");
        }
        if (item.requiredBecause() == null || item.requiredBecause().isBlank()) {
            throw new ChecklistValidationException("Missing required_because");
        }
        if (item.confidence() == null || !CONFIDENCE_VALUES.contains(item.confidence().toLowerCase(Locale.ROOT))) {
            throw new ChecklistValidationException("Unsupported confidence");
        }
        if (item.citations() == null || item.citations().isEmpty()) {
            throw new ChecklistValidationException("Missing citations");
        }

        List<Citation> citations = item.citations().stream()
                .map(citation -> validateAndNormalizeCitation(citation, resultsBySection))
                .toList();

        DocumentAgeRequirement ageRequirement = normalizeAgeRequirement(item.documentAgeRequirement(), citations, resultsBySection);

        List<XmlFact> triggeringFacts = normalizeTriggeringFacts(item.triggeringXmlFacts(), profile);

        return new RequiredDocument(
                item.documentName().trim(),
                item.category(),
                item.required(),
                item.requiredBecause().trim(),
                ageRequirement,
                triggeringFacts,
                item.acceptableAlternatives() == null ? List.of() : List.copyOf(item.acceptableAlternatives()),
                item.confidence().toLowerCase(Locale.ROOT),
                citations
        );
    }

    private static DocumentAgeRequirement normalizeAgeRequirement(
            GeneratedDocumentAgeRequirement ageRequirement,
            List<Citation> citations,
            Map<String, List<RetrievalResult>> resultsBySection
    ) {
        if (ageRequirement == null) {
            return DocumentAgeRequirement.unknown();
        }

        String citationContext = citations.stream()
                .flatMap(citation -> sectionContext(citation.sectionId(), resultsBySection).stream())
                .collect(Collectors.joining("\n"));

        return new DocumentAgeRequirement(
                groundedAgeField(ageRequirement.lookbackPeriod(), citationContext),
                groundedAgeField(ageRequirement.freshnessRule(), citationContext),
                groundedAgeField(ageRequirement.asOfDateBasis(), citationContext)
        );
    }

    private static String groundedAgeField(String value, String citationContext) {
        if (value == null || value.isBlank() || "unknown".equalsIgnoreCase(value.trim())) {
            return "unknown";
        }
        String trimmed = value.trim();
        if (normalize(citationContext).contains(normalize(trimmed))) {
            return trimmed;
        }
        return "unknown";
    }

    private static List<String> sectionContext(String sectionId, Map<String, List<RetrievalResult>> resultsBySection) {
        List<RetrievalResult> sectionResults = resultsBySection.get(sectionId);
        if (sectionResults == null) {
            return List.of();
        }
        return sectionResults.stream()
                .map(result -> (result.childText() == null ? "" : result.childText()) + "\n"
                        + (result.parentText() == null ? "" : result.parentText()))
                .toList();
    }

    private static List<XmlFact> normalizeTriggeringFacts(List<GeneratedXmlFact> generatedFacts, LoanProfile profile) {
        if (generatedFacts == null || generatedFacts.isEmpty()) {
            return List.of();
        }

        List<XmlFact> facts = new ArrayList<>();
        for (GeneratedXmlFact generatedFact : generatedFacts) {
            if (generatedFact.xmlField() == null || generatedFact.value() == null) {
                continue;
            }
            String path = profile.factsForField(generatedFact.xmlField()).stream()
                    .filter(fact -> generatedFact.value().equals(fact.value()))
                    .map(XmlFact::xmlPath)
                    .findFirst()
                    .orElse(null);
            facts.add(new XmlFact(path, generatedFact.xmlField(), generatedFact.value()));
        }
        return List.copyOf(facts);
    }

    private static Citation validateAndNormalizeCitation(
            ChecklistGeneratedCitation citation,
            Map<String, List<RetrievalResult>> resultsBySection
    ) {
        if (citation.sectionId() == null || !resultsBySection.containsKey(citation.sectionId())) {
            throw new ChecklistValidationException("Citation section_id was not selected by retrieval");
        }
        if (citation.sourceText() == null || citation.sourceText().isBlank()) {
            throw new ChecklistValidationException("Citation source_text is required");
        }

        String sectionContext = sectionContext(citation.sectionId(), resultsBySection).stream()
                .collect(Collectors.joining("\n"));

        String sourceText = exactSourceText(citation.sourceText(), sectionContext)
                .or(() -> repairSourceText(citation.sourceText(), sectionContext))
                .orElseThrow(() -> new ChecklistValidationException("Citation source_text was not present in selected context"));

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
