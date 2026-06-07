package com.touchlessautomation.rag.generation;

import com.touchlessautomation.rag.retrieval.RerankerMetadata;
import com.touchlessautomation.rag.retrieval.RetrievalResponse;
import com.touchlessautomation.rag.retrieval.RetrievalResult;

import java.util.List;
import java.util.Map;

final class GenerationTestFixtures {

    private GenerationTestFixtures() {
    }

    static RetrievalResponse retrievalResponse() {
        return new RetrievalResponse(
                "What are the LTV ratios for a principal residence?",
                "Fannie_Mae",
                5,
                true,
                new RerankerMetadata(true, true, false, "placeholder", "placeholder", 1.0),
                List.of(new RetrievalResult(
                        10L,
                        20L,
                        "B2-1.2-01",
                        "B2-1.2-01-table-1",
                        0.9,
                        0.8,
                        0.7,
                        0.95,
                        "principal residence maximum LTV ratio is 97%",
                        "B2-1.2-01 LTV Ratios. principal residence maximum LTV ratio is 97%",
                        Map.of(
                                "agency", "Fannie_Mae",
                                "guidelineVersion", "2026-05-06",
                                "isCurrent", true
                        )
                )),
                1,
                1
        );
    }
}
