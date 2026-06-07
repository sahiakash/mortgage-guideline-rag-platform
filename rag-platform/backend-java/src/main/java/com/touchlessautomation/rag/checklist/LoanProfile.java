package com.touchlessautomation.rag.checklist;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public record LoanProfile(
        String duSpecVersion,
        String loanIdentifier,
        String loanPurpose,
        String refinanceType,
        String mortgageType,
        String occupancy,
        String constructionMethod,
        Integer unitCount,
        String baseLoanAmount,
        Boolean propertyInProject,
        Boolean pudIndicator,
        Integer borrowerCount,
        boolean foreignIncome,
        boolean seasonalIncome,
        List<String> incomeTypes,
        List<String> assetTypes,
        List<String> liabilityTypes,
        List<XmlFact> xmlFacts
) {
    List<XmlFact> factsForField(String field) {
        return xmlFacts.stream()
                .filter(fact -> field.equals(fact.field()))
                .toList();
    }

    boolean hasQualifyingIncome() {
        return incomeTypes != null && !incomeTypes.isEmpty();
    }

    boolean hasLiquidAssets() {
        if (assetTypes == null) {
            return false;
        }
        Set<String> liquid = Set.of(
                "CheckingAccount", "SavingsAccount", "MoneyMarketFund",
                "CertificateOfDepositTimeDeposit", "MutualFund", "Stock"
        );
        return assetTypes.stream().anyMatch(liquid::contains);
    }

    boolean hasGiftAssets() {
        return assetTypes != null && assetTypes.contains("GiftOfCash");
    }

    boolean hasRetirementAssets() {
        return assetTypes != null && assetTypes.contains("RetirementFund");
    }

    boolean hasHeloc() {
        return liabilityTypes != null && liabilityTypes.contains("HELOC");
    }

    boolean isRefinance() {
        return "Refinance".equalsIgnoreCase(loanPurpose);
    }

    boolean isLimitedCashOutRefinance() {
        return isRefinance() && "LimitedCashOut".equalsIgnoreCase(refinanceType);
    }

    boolean isManufactured() {
        return "Manufactured".equalsIgnoreCase(constructionMethod);
    }

    boolean isConventional() {
        return mortgageType == null || "Conventional".equalsIgnoreCase(mortgageType);
    }

    LoanSummary toSummary() {
        return new LoanSummary(
                loanPurpose,
                refinanceType,
                mortgageType,
                occupancy,
                constructionMethod,
                unitCount,
                distinct(incomeTypes),
                distinct(assetTypes),
                distinct(liabilityTypes)
        );
    }

    private static List<String> distinct(List<String> values) {
        if (values == null) {
            return List.of();
        }
        return List.copyOf(new LinkedHashSet<>(values));
    }
}
