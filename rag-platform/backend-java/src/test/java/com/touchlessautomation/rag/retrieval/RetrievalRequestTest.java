package com.touchlessautomation.rag.retrieval;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RetrievalRequestTest {

    @Test
    void normalizedAppliesSafeDefaults() {
        NormalizedRetrievalRequest normalized = new RetrievalRequest(
                " occupancy types ",
                null,
                " ",
                null,
                null
        ).normalized();

        assertThat(normalized.query()).isEqualTo("occupancy types");
        assertThat(normalized.agency()).isEqualTo("Fannie_Mae");
        assertThat(normalized.sectionId()).isNull();
        assertThat(normalized.topK()).isEqualTo(10);
        assertThat(normalized.currentOnly()).isTrue();
    }

    @Test
    void normalizedCapsTopK() {
        NormalizedRetrievalRequest normalized = new RetrievalRequest(
                "income analysis",
                "Fannie_Mae",
                null,
                500,
                false
        ).normalized();

        assertThat(normalized.topK()).isEqualTo(50);
        assertThat(normalized.currentOnly()).isFalse();
    }

    @Test
    void normalizedRejectsBlankQuery() {
        RetrievalRequest request = new RetrievalRequest(" ", "Fannie_Mae", null, 5, true);

        assertThatThrownBy(request::normalized)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("query must not be blank");
    }
}
