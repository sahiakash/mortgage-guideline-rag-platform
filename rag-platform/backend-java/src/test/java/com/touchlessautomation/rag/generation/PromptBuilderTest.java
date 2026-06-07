package com.touchlessautomation.rag.generation;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PromptBuilderTest {

    @Test
    void promptIncludesComplianceInstructionsAndRetrievedContext() {
        String prompt = new PromptBuilder().build(
                new RagQueryRequest(
                        "What are the LTV ratios for a principal residence?",
                        "Fannie_Mae",
                        null,
                        5,
                        true
                ),
                GenerationTestFixtures.retrievalResponse()
        );

        assertThat(prompt).contains("Answer only from the provided SOURCE blocks");
        assertThat(prompt).contains(GeneratedAnswerValidator.COMPLIANCE_ERROR);
        assertThat(prompt).contains("section_id: B2-1.2-01");
        assertThat(prompt).contains("excerpt: principal residence maximum LTV ratio is 97%");
        assertThat(prompt).contains("principal residence maximum LTV ratio is 97%");
        assertThat(prompt).contains("\"citations\"");
    }
}
