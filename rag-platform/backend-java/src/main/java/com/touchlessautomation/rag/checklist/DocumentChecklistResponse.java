package com.touchlessautomation.rag.checklist;

import com.touchlessautomation.rag.generation.ModelMetadata;

import java.util.List;

public record DocumentChecklistResponse(
        Long auditId,
        LoanSummary loanSummary,
        List<RequiredDocument> requiredDocuments,
        List<String> warnings,
        ModelMetadata model
) {
    DocumentChecklistResponse withAuditId(long auditId) {
        return new DocumentChecklistResponse(
                auditId,
                loanSummary,
                requiredDocuments,
                warnings,
                model
        );
    }
}
