package com.touchlessautomation.rag.checklist;

import com.fasterxml.jackson.annotation.JsonProperty;

record GeneratedDocumentAgeRequirement(
        @JsonProperty("lookback_period") String lookbackPeriod,
        @JsonProperty("freshness_rule") String freshnessRule,
        @JsonProperty("as_of_date_basis") String asOfDateBasis
) {
}
