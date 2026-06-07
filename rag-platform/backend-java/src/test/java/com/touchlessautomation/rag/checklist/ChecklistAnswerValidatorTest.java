package com.touchlessautomation.rag.checklist;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChecklistAnswerValidatorTest {

    private final ChecklistAnswerValidator validator = new ChecklistAnswerValidator(new ObjectMapper());

    @Test
    void acceptsGroundedChecklistItemWithAgeRequirement() {
        String rawJson = """
                {
                  "required_documents": [
                    {
                      "document_name": "IRS Form 4506-C",
                      "category": "Compliance",
                      "required": true,
                      "required_because": "Borrower income is used for qualifying.",
                      "document_age_requirement": {
                        "lookback_period": "valid for 120 days after completion (including signature) by the borrower.",
                        "freshness_rule": "unknown",
                        "as_of_date_basis": "unknown"
                      },
                      "triggering_xml_facts": [
                        { "xml_field": "IncomeType", "value": "Base" }
                      ],
                      "acceptable_alternatives": [],
                      "confidence": "high",
                      "citations": [
                        {
                          "agency": "Fannie_Mae",
                          "section_id": "B3-2-02",
                          "guideline_version": "2026-05-06",
                          "source_text": "IRS Form 4506-C is valid for 120 days after completion (including signature) by the borrower."
                        }
                      ]
                    }
                  ],
                  "compliance_error": null
                }
                """;

        var documents = validator.validate(
                rawJson,
                ChecklistTestFixtures.irs4506RetrievalResponse(),
                ChecklistTestFixtures.minimalPurchaseProfile()
        );

        assertThat(documents).hasSize(1);
        assertThat(documents.getFirst().documentName()).isEqualTo("IRS Form 4506-C");
        assertThat(documents.getFirst().documentAgeRequirement().lookbackPeriod())
                .contains("120 days");
        assertThat(documents.getFirst().citations()).hasSize(1);
    }

    @Test
    void downgradesUncitedAgeRequirementToUnknown() {
        String rawJson = """
                {
                  "required_documents": [
                    {
                      "document_name": "Bank Statements",
                      "category": "Assets",
                      "required": true,
                      "required_because": "Liquid assets are used for closing.",
                      "document_age_requirement": {
                        "lookback_period": "two most recent months",
                        "freshness_rule": "must be consecutive",
                        "as_of_date_basis": "application date"
                      },
                      "triggering_xml_facts": [
                        { "xml_field": "AssetType", "value": "CheckingAccount" }
                      ],
                      "acceptable_alternatives": [],
                      "confidence": "medium",
                      "citations": [
                        {
                          "agency": "Fannie_Mae",
                          "section_id": "B3-2-02",
                          "guideline_version": "2026-05-06",
                          "source_text": "IRS Form 4506-C is valid for 120 days after completion (including signature) by the borrower."
                        }
                      ]
                    }
                  ],
                  "compliance_error": null
                }
                """;

        var documents = validator.validate(
                rawJson,
                ChecklistTestFixtures.irs4506RetrievalResponse(),
                ChecklistTestFixtures.minimalPurchaseProfile()
        );

        assertThat(documents.getFirst().documentAgeRequirement().lookbackPeriod()).isEqualTo("unknown");
        assertThat(documents.getFirst().documentAgeRequirement().freshnessRule()).isEqualTo("unknown");
        assertThat(documents.getFirst().documentAgeRequirement().asOfDateBasis()).isEqualTo("unknown");
    }

    @Test
    void skipsItemsWithInvalidCitationsInsteadOfFailingEntireChecklist() {
        String rawJson = """
                {
                  "required_documents": [
                    {
                      "document_name": "Unsupported Document",
                      "category": "Other",
                      "required": true,
                      "required_because": "Unsupported",
                      "document_age_requirement": {
                        "lookback_period": "unknown",
                        "freshness_rule": "unknown",
                        "as_of_date_basis": "unknown"
                      },
                      "triggering_xml_facts": [],
                      "acceptable_alternatives": [],
                      "confidence": "low",
                      "citations": [
                        {
                          "agency": "Fannie_Mae",
                          "section_id": "B9-9.9-99",
                          "guideline_version": "2026-05-06",
                          "source_text": "not in context"
                        }
                      ]
                    },
                    {
                      "document_name": "IRS Form 4506-C",
                      "category": "Compliance",
                      "required": true,
                      "required_because": "Borrower income is used for qualifying.",
                      "document_age_requirement": {
                        "lookback_period": "unknown",
                        "freshness_rule": "unknown",
                        "as_of_date_basis": "unknown"
                      },
                      "triggering_xml_facts": [
                        { "xml_field": "IncomeType", "value": "Base" }
                      ],
                      "acceptable_alternatives": [],
                      "confidence": "high",
                      "citations": [
                        {
                          "agency": "Fannie_Mae",
                          "section_id": "B3-2-02",
                          "guideline_version": "2026-05-06",
                          "source_text": "IRS Form 4506-C is valid for 120 days after completion (including signature) by the borrower."
                        }
                      ]
                    }
                  ],
                  "compliance_error": null
                }
                """;

        var documents = validator.validate(
                rawJson,
                ChecklistTestFixtures.irs4506RetrievalResponse(),
                ChecklistTestFixtures.minimalPurchaseProfile()
        );

        assertThat(documents).hasSize(1);
        assertThat(documents.getFirst().documentName()).isEqualTo("IRS Form 4506-C");
    }

    @Test
    void rejectsMalformedJson() {
        assertThatThrownBy(() -> validator.validate(
                "not json",
                ChecklistTestFixtures.irs4506RetrievalResponse(),
                ChecklistTestFixtures.minimalPurchaseProfile()
        )).isInstanceOf(ChecklistValidationException.class);
    }
}
