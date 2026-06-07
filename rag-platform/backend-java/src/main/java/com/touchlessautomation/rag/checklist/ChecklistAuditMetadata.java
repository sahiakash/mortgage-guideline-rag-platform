package com.touchlessautomation.rag.checklist;

import com.touchlessautomation.rag.retrieval.RetrievalResponse;

import java.util.List;
import java.util.Map;

record ChecklistAuditMetadata(
        LoanProfile loanProfile,
        List<DocumentTrigger> triggers,
        Map<String, TriggerRetrievalDiagnostic> triggerRetrievals,
        RetrievalResponse mergedRetrieval,
        List<String> warnings,
        String failureReason
) {
}

record TriggerRetrievalDiagnostic(
        String category,
        String topic,
        String query,
        int resultCount
) {
}
