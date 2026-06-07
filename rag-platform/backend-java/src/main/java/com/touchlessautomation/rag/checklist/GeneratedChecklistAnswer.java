package com.touchlessautomation.rag.checklist;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

record GeneratedChecklistAnswer(
        @JsonProperty("required_documents") List<GeneratedChecklistItem> requiredDocuments,
        @JsonProperty("compliance_error") String complianceError
) {
}
