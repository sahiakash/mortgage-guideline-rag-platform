package com.touchlessautomation.rag.generation;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

record GeneratedAnswer(
        String answer,
        @JsonProperty("decision_basis") List<String> decisionBasis,
        List<GeneratedCitation> citations,
        String confidence,
        @JsonProperty("compliance_error") String complianceError
) {
}
