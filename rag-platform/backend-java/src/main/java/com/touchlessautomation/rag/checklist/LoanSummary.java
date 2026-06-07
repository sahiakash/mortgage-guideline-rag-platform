package com.touchlessautomation.rag.checklist;

import java.util.List;

public record LoanSummary(
        String loanPurpose,
        String refinanceType,
        String mortgageType,
        String occupancy,
        String constructionMethod,
        Integer unitCount,
        List<String> incomeTypes,
        List<String> assetTypes,
        List<String> liabilityTypes
) {
}
