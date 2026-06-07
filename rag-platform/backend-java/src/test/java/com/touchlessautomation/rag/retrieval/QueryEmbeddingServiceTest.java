package com.touchlessautomation.rag.retrieval;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class QueryEmbeddingServiceTest {

    private final QueryEmbeddingService embeddingService = new QueryEmbeddingService();

    @Test
    void embedReturnsExpectedDimension() {
        double[] embedding = embeddingService.embed("B2-1.2-01 LTV ratios");

        assertThat(embedding).hasSize(1024);
    }

    @Test
    void embedIsDeterministic() {
        double[] first = embeddingService.embed("occupancy types");
        double[] second = embeddingService.embed("occupancy types");

        assertThat(second).containsExactly(first);
    }

    @Test
    void vectorLiteralCanBeCastByPgvectorQueries() {
        String literal = embeddingService.toVectorLiteral(embeddingService.embed("income analysis"));

        assertThat(literal).startsWith("[");
        assertThat(literal).endsWith("]");
        assertThat(literal.split(",")).hasSize(1024);
    }
}
