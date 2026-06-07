package com.touchlessautomation.rag.generation;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GeneratedAnswerValidatorTest {

    private final GeneratedAnswerValidator validator = new GeneratedAnswerValidator(new ObjectMapper());

    @Test
    void acceptsValidGroundedAnswer() {
        String rawJson = """
                {
                  "answer": "The maximum LTV ratio is 97%.",
                  "decision_basis": ["The retrieved LTV section states the maximum ratio."],
                  "citations": [
                    {
                      "agency": "Fannie_Mae",
                      "section_id": "B2-1.2-01",
                      "guideline_version": "2026-05-06",
                      "source_text": "principal residence maximum LTV ratio is 97%"
                    }
                  ],
                  "confidence": "high",
                  "compliance_error": null
                }
                """;

        GroundedAnswerResponse response = validator.validate(
                rawJson,
                GenerationTestFixtures.retrievalResponse(),
                "gemma4:e2b"
        );

        assertThat(response.answer()).contains("97%");
        assertThat(response.citations()).hasSize(1);
        assertThat(response.complianceError()).isNull();
    }

    @Test
    void rejectsCitationOutsideRetrievedContext() {
        String rawJson = """
                {
                  "answer": "The answer is based on a different section.",
                  "decision_basis": ["Unsupported"],
                  "citations": [
                    {
                      "agency": "Fannie_Mae",
                      "section_id": "B9-9.9-99",
                      "guideline_version": "2026-05-06",
                      "source_text": "not in context"
                    }
                  ],
                  "confidence": "medium",
                  "compliance_error": null
                }
                """;

        assertThatThrownBy(() -> validator.validate(rawJson, GenerationTestFixtures.retrievalResponse(), "gemma4:e2b"))
                .isInstanceOf(GeneratedAnswerValidationException.class)
                .hasMessageContaining("section_id");
    }

    @Test
    void acceptsExactComplianceError() {
        String rawJson = """
                {
                  "answer": "COMPLIANCE ERROR: Scenario parameters not covered within guidelines.",
                  "decision_basis": [],
                  "citations": [],
                  "confidence": "low",
                  "compliance_error": "COMPLIANCE ERROR: Scenario parameters not covered within guidelines."
                }
                """;

        GroundedAnswerResponse response = validator.validate(
                rawJson,
                GenerationTestFixtures.retrievalResponse(),
                "gemma4:e2b"
        );

        assertThat(response.complianceError()).isEqualTo(GeneratedAnswerValidator.COMPLIANCE_ERROR);
        assertThat(response.citations()).isEmpty();
    }

    @Test
    void acceptsCitationWithNormalizedWhitespace() {
        String rawJson = """
                {
                  "answer": "The maximum LTV ratio is 97%.",
                  "decision_basis": ["The retrieved LTV section states the maximum ratio."],
                  "citations": [
                    {
                      "agency": "Fannie_Mae",
                      "section_id": "B2-1.2-01",
                      "guideline_version": "2026-05-06",
                      "source_text": "principal residence   maximum LTV ratio is 97%"
                    }
                  ],
                  "confidence": "high",
                  "compliance_error": null
                }
                """;

        GroundedAnswerResponse response = validator.validate(
                rawJson,
                GenerationTestFixtures.retrievalResponse(),
                "gemma4:e2b"
        );

        assertThat(response.complianceError()).isNull();
        assertThat(response.citations()).hasSize(1);
    }

    @Test
    void repairsParaphrasedCitationWithExactContextTextFromSameSection() {
        String rawJson = """
                {
                  "answer": "The maximum LTV ratio is 97%.",
                  "decision_basis": ["The retrieved LTV section states the maximum ratio."],
                  "citations": [
                    {
                      "agency": "Fannie_Mae",
                      "section_id": "B2-1.2-01",
                      "guideline_version": "2026-05-06",
                      "source_text": "maximum loan-to-value for a principal residence is 97 percent"
                    }
                  ],
                  "confidence": "high",
                  "compliance_error": null
                }
                """;

        GroundedAnswerResponse response = validator.validate(
                rawJson,
                GenerationTestFixtures.retrievalResponse(),
                "gemma4:e2b"
        );

        assertThat(response.complianceError()).isNull();
        assertThat(response.citations())
                .extracting(Citation::sourceText)
                .containsExactly("principal residence maximum LTV ratio is 97%");
    }

    @Test
    void rejectsIrreparableCitationSourceTextFromSelectedSection() {
        String rawJson = """
                {
                  "answer": "The maximum LTV ratio is 97%.",
                  "decision_basis": ["The retrieved LTV section states the maximum ratio."],
                  "citations": [
                    {
                      "agency": "Fannie_Mae",
                      "section_id": "B2-1.2-01",
                      "guideline_version": "2026-05-06",
                      "source_text": "commercial construction financing eligibility"
                    }
                  ],
                  "confidence": "high",
                  "compliance_error": null
                }
                """;

        assertThatThrownBy(() -> validator.validate(rawJson, GenerationTestFixtures.retrievalResponse(), "gemma4:e2b"))
                .isInstanceOf(GeneratedAnswerValidationException.class)
                .hasMessageContaining("source_text");
    }
}
