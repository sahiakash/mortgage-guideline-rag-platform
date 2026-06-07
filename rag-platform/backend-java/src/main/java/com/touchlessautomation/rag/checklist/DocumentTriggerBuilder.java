package com.touchlessautomation.rag.checklist;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
class DocumentTriggerBuilder {

    List<DocumentTrigger> build(LoanProfile profile) {
        Map<String, DocumentTrigger> triggers = new LinkedHashMap<>();

        if (profile.hasQualifyingIncome()) {
            List<String> variableIncomeTypes = profile.incomeTypes().stream()
                    .filter(incomeType -> List.of("Overtime", "Bonus").contains(incomeType))
                    .toList();
            String variableIncomeText = variableIncomeTypes.isEmpty()
                    ? ""
                    : " Include " + String.join(" and ", variableIncomeTypes)
                    + " income documentation in the same answer.";
            addTrigger(triggers, new DocumentTrigger(
                    "Income",
                    "Qualifying income documentation",
                    "What income documentation is required for qualifying employment income and IRS Form 4506-C validity?"
                            + variableIncomeText,
                    profile.factsForField("IncomeType")
            ));
            addTrigger(triggers, new DocumentTrigger(
                    "Compliance",
                    "Tax transcript authorization",
                    "When is IRS Form 4506-C required and how long is it valid after completion or signature?",
                    profile.factsForField("IncomeType")
            ));
        }

        if (profile.incomeTypes().contains("Overtime") && !profile.hasQualifyingIncome()) {
            addTrigger(triggers, new DocumentTrigger(
                    "Income",
                    "Overtime income documentation",
                    "What documentation is required for overtime income and how many years or months must be documented?",
                    profile.factsForField("IncomeType").stream()
                            .filter(fact -> "Overtime".equals(fact.value()))
                            .toList()
            ));
        }

        if (profile.incomeTypes().contains("Bonus") && !profile.hasQualifyingIncome()) {
            addTrigger(triggers, new DocumentTrigger(
                    "Income",
                    "Bonus income documentation",
                    "What documentation is required for bonus income and how many years must be documented?",
                    profile.factsForField("IncomeType").stream()
                            .filter(fact -> "Bonus".equals(fact.value()))
                            .toList()
            ));
        }

        if (profile.seasonalIncome()) {
            addTrigger(triggers, new DocumentTrigger(
                    "Income",
                    "Seasonal income documentation",
                    "What documentation is required for seasonal income?",
                    profile.factsForField("SeasonalIncomeIndicator")
            ));
        }

        if (profile.foreignIncome()) {
            addTrigger(triggers, new DocumentTrigger(
                    "Income",
                    "Foreign income documentation",
                    "What documentation is required for foreign income used for qualifying?",
                    profile.factsForField("ForeignIncomeIndicator")
            ));
        }

        if (profile.hasLiquidAssets()) {
            addTrigger(triggers, new DocumentTrigger(
                    "Assets",
                    "Bank statement asset documentation",
                    "What are the asset documentation requirements for bank statements and how recent must they be?",
                    profile.factsForField("AssetType")
            ));
        }

        if (profile.hasRetirementAssets()) {
            addTrigger(triggers, new DocumentTrigger(
                    "Assets",
                    "Retirement account asset documentation",
                    "What documentation is required for retirement fund assets used for reserves or closing?",
                    profile.factsForField("AssetType").stream()
                            .filter(fact -> "RetirementFund".equals(fact.value()))
                            .toList()
            ));
        }

        if (profile.hasGiftAssets()) {
            addTrigger(triggers, new DocumentTrigger(
                    "Assets",
                    "Gift funds documentation",
                    "What documentation is required for gift of cash assets?",
                    profile.factsForField("AssetType").stream()
                            .filter(fact -> "GiftOfCash".equals(fact.value()))
                            .toList()
            ));
        }

        if (profile.isRefinance()) {
            addTrigger(triggers, new DocumentTrigger(
                    "Refinance",
                    "Refinance transaction documentation",
                    "What documents are required for refinance transactions?",
                    profile.factsForField("LoanPurposeType")
            ));
        }

        if (profile.isLimitedCashOutRefinance()) {
            addTrigger(triggers, new DocumentTrigger(
                    "Refinance",
                    "Limited cash-out refinance documentation",
                    "What documents are required for limited cash-out refinance transactions?",
                    mergeFacts(
                            profile.factsForField("LoanPurposeType"),
                            profile.factsForField("RefinanceCashOutDeterminationType")
                    )
            ));
        }

        if (profile.hasHeloc()) {
            addTrigger(triggers, new DocumentTrigger(
                    "Liabilities",
                    "HELOC and subordinate financing documentation",
                    "What documentation is required for subordinate financing or HELOC on a refinance?",
                    mergeFacts(
                            profile.factsForField("LiabilityType"),
                            profile.factsForField("HELOCMaximumBalanceAmount")
                    )
            ));
        }

        if (profile.isManufactured()) {
            addTrigger(triggers, new DocumentTrigger(
                    "Property",
                    "Manufactured housing documentation",
                    "What documentation is required for manufactured housing?",
                    profile.factsForField("ConstructionMethodType")
            ));
        }

        if (Boolean.TRUE.equals(profile.propertyInProject())) {
            addTrigger(triggers, new DocumentTrigger(
                    "Property",
                    "Condo or project property documentation",
                    "What documentation is required for property in a project or condominium?",
                    profile.factsForField("PropertyInProjectIndicator")
            ));
        }

        if ("SecondHome".equals(profile.occupancy())) {
            addTrigger(triggers, new DocumentTrigger(
                    "Property",
                    "Second home occupancy documentation",
                    "What documentation requirements apply to second home occupancy?",
                    profile.factsForField("PropertyUsageType")
            ));
        }

        if ("Investment".equals(profile.occupancy())) {
            addTrigger(triggers, new DocumentTrigger(
                    "Property",
                    "Investment property documentation",
                    "What documentation requirements apply to investment property occupancy?",
                    profile.factsForField("PropertyUsageType")
            ));
        }

        if ("Purchase".equals(profile.loanPurpose())) {
            addTrigger(triggers, new DocumentTrigger(
                    "Property",
                    "Purchase transaction documentation",
                    "What documents are required for purchase transactions?",
                    profile.factsForField("LoanPurposeType")
            ));
        }

        return new ArrayList<>(triggers.values());
    }

    private static void addTrigger(Map<String, DocumentTrigger> triggers, DocumentTrigger trigger) {
        triggers.putIfAbsent(trigger.category() + ":" + trigger.topic(), trigger);
    }

    private static List<XmlFact> mergeFacts(List<XmlFact> first, List<XmlFact> second) {
        List<XmlFact> merged = new ArrayList<>(first);
        merged.addAll(second);
        return merged;
    }
}
