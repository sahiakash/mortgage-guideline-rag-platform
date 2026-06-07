package com.touchlessautomation.rag.checklist;

public record DocumentAgeRequirement(
        String lookbackPeriod,
        String freshnessRule,
        String asOfDateBasis
) {
    static DocumentAgeRequirement unknown() {
        return new DocumentAgeRequirement("unknown", "unknown", "unknown");
    }
}
