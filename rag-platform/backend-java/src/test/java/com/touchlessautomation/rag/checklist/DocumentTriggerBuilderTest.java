package com.touchlessautomation.rag.checklist;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentTriggerBuilderTest {

    private final DocumentTriggerBuilder triggerBuilder = new DocumentTriggerBuilder();
    private final DuXmlParser parser = new DuXmlParser();

    @Test
    void mapsIncomeAssetsRefinanceHelocAndManufacturedTriggers() throws Exception {
        LoanProfile purchaseProfile = parser.parse(Files.newInputStream(ChecklistTestFixtures.sampleXml(
                "DI-C01_DU Spec 1.9.1_Fixed Primary Attchd.xml"
        )));
        var purchaseTriggers = triggerBuilder.build(purchaseProfile);
        assertThat(purchaseTriggers).extracting(DocumentTrigger::category)
                .contains("Income", "Assets", "Property", "Compliance");

        LoanProfile refiProfile = parser.parse(Files.newInputStream(ChecklistTestFixtures.sampleXml(
                "DI-C04_DU Spec 1.9.1_Refi LCO HELOC.xml"
        )));
        var refiTriggers = triggerBuilder.build(refiProfile);
        assertThat(refiTriggers).extracting(DocumentTrigger::category)
                .contains("Refinance", "Liabilities", "Income", "Assets");

        LoanProfile manufacturedProfile = parser.parse(Files.newInputStream(ChecklistTestFixtures.sampleXml(
                "DI-C08_DU Spec 1.9.1_Purchase Manufactured.xml"
        )));
        var manufacturedTriggers = triggerBuilder.build(manufacturedProfile);
        assertThat(manufacturedTriggers).extracting(DocumentTrigger::topic)
                .anyMatch(topic -> topic.toLowerCase().contains("manufactured"));
    }

    @Test
    void eachTriggerIncludesRetrievalQueryAndFacts() throws Exception {
        LoanProfile profile = parser.parse(Files.newInputStream(ChecklistTestFixtures.sampleXml(
                "DI-C01_DU Spec 1.9.1_Fixed Primary Attchd.xml"
        )));

        assertThat(triggerBuilder.build(profile))
                .allSatisfy(trigger -> {
                    assertThat(trigger.retrievalQuery()).isNotBlank();
                    assertThat(trigger.triggeringFacts()).isNotEmpty();
                });
    }
}
