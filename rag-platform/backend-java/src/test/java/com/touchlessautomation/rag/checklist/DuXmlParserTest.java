package com.touchlessautomation.rag.checklist;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DuXmlParserTest {

    private final DuXmlParser parser = new DuXmlParser();

    @Test
    void extractsPurchaseConventionalPrimaryResidenceFromC01Sample() throws Exception {
        LoanProfile profile = parser.parse(Files.newInputStream(ChecklistTestFixtures.sampleXml(
                "DI-C01_DU Spec 1.9.1_Fixed Primary Attchd.xml"
        )));

        assertThat(profile.duSpecVersion()).isEqualTo("DU Spec 1.9.1");
        assertThat(profile.loanIdentifier()).isEqualTo("C01_v1.9");
        assertThat(profile.loanPurpose()).isEqualTo("Purchase");
        assertThat(profile.mortgageType()).isEqualTo("Conventional");
        assertThat(profile.occupancy()).isEqualTo("PrimaryResidence");
        assertThat(profile.constructionMethod()).isEqualTo("SiteBuilt");
        assertThat(profile.unitCount()).isEqualTo(1);
        assertThat(profile.incomeTypes()).contains("Base", "Overtime", "Bonus");
        assertThat(profile.assetTypes()).contains("CheckingAccount");
        assertThat(profile.liabilityTypes()).contains("Revolving", "Installment");
        assertThat(profile.foreignIncome()).isFalse();
        assertThat(profile.seasonalIncome()).isFalse();
    }

    @Test
    void extractsLimitedCashOutRefinanceAndHelocFromC04Sample() throws Exception {
        LoanProfile profile = parser.parse(Files.newInputStream(ChecklistTestFixtures.sampleXml(
                "DI-C04_DU Spec 1.9.1_Refi LCO HELOC.xml"
        )));

        assertThat(profile.loanPurpose()).isEqualTo("Refinance");
        assertThat(profile.refinanceType()).isEqualTo("LimitedCashOut");
        assertThat(profile.mortgageType()).isEqualTo("Conventional");
        assertThat(profile.liabilityTypes()).contains("HELOC");
        assertThat(profile.assetTypes()).contains("RetirementFund", "CheckingAccount");
        assertThat(profile.hasHeloc()).isTrue();
        assertThat(profile.isLimitedCashOutRefinance()).isTrue();
    }

    @Test
    void extractsManufacturedHousingFromC08Sample() throws Exception {
        LoanProfile profile = parser.parse(Files.newInputStream(ChecklistTestFixtures.sampleXml(
                "DI-C08_DU Spec 1.9.1_Purchase Manufactured.xml"
        )));

        assertThat(profile.constructionMethod()).isEqualTo("Manufactured");
        assertThat(profile.isManufactured()).isTrue();
    }

    @Test
    void rejectsBlankXml() {
        assertThatThrownBy(() -> parser.parse(new ByteArrayInputStream(new byte[0])))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("empty");
    }

    @Test
    void rejectsMalformedXml() {
        byte[] malformed = "<MESSAGE><LOAN>".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> parser.parse(new ByteArrayInputStream(malformed)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Malformed");
    }

    @Test
    void rejectsDoctypeXml() {
        String doctypeXml = """
                <?xml version="1.0"?>
                <!DOCTYPE foo [
                  <!ENTITY xxe SYSTEM "file:///etc/passwd">
                ]>
                <MESSAGE>&xxe;</MESSAGE>
                """;
        assertThatThrownBy(() -> parser.parse(new ByteArrayInputStream(doctypeXml.getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
