package com.touchlessautomation.rag.checklist;

import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Component
public class DuXmlParser {

    static final int MAX_XML_BYTES = 10 * 1024 * 1024;

    private static final Set<String> SCALAR_FIELDS = Set.of(
            "AboutVersionIdentifier",
            "LoanIdentifier",
            "LoanPurposeType",
            "RefinanceCashOutDeterminationType",
            "MortgageType",
            "BaseLoanAmount",
            "PropertyUsageType",
            "ConstructionMethodType",
            "FinancedUnitCount",
            "PropertyInProjectIndicator",
            "PUDIndicator",
            "BorrowerCount",
            "HELOCMaximumBalanceAmount"
    );

    private static final Set<String> REPEATED_FIELDS = Set.of(
            "IncomeType",
            "AssetType",
            "LiabilityType"
    );

    private static final Set<String> DU_EXTENSION_FIELDS = Set.of(
            "ForeignIncomeIndicator",
            "SeasonalIncomeIndicator"
    );

    LoanProfile parse(InputStream inputStream) {
        if (inputStream == null) {
            throw new IllegalArgumentException("XML input stream is required");
        }

        byte[] xmlBytes = readAllBytes(inputStream);
        if (xmlBytes.length == 0) {
            throw new IllegalArgumentException("XML file is empty");
        }
        if (xmlBytes.length > MAX_XML_BYTES) {
            throw new IllegalArgumentException("XML file exceeds maximum size of " + MAX_XML_BYTES + " bytes");
        }

        Document document = parseDocument(xmlBytes);
        List<XmlFact> facts = new ArrayList<>();
        collectFacts(document.getDocumentElement(), "", facts);

        return normalizeProfile(facts);
    }

    private static byte[] readAllBytes(InputStream inputStream) {
        try {
            return inputStream.readAllBytes();
        } catch (IOException exception) {
            throw new IllegalArgumentException("Failed to read XML input", exception);
        }
    }

    private static Document parseDocument(byte[] xmlBytes) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setExpandEntityReferences(false);

            DocumentBuilder builder = factory.newDocumentBuilder();
            return builder.parse(new InputSource(new ByteArrayInputStream(xmlBytes)));
        } catch (ParserConfigurationException | SAXException | IOException exception) {
            throw new IllegalArgumentException("Malformed or unsupported XML", exception);
        }
    }

    private static void collectFacts(Element element, String parentPath, List<XmlFact> facts) {
        String localName = element.getLocalName();
        if (localName == null) {
            localName = element.getNodeName();
        }

        String path = parentPath.isEmpty() ? "/" + localName : parentPath + "/" + localName;
        String text = element.getTextContent() == null ? "" : element.getTextContent().trim();

        if (!text.isBlank() && element.getChildNodes().getLength() == 1
                && element.getFirstChild().getNodeType() == Node.TEXT_NODE) {
            if (SCALAR_FIELDS.contains(localName) || REPEATED_FIELDS.contains(localName)) {
                facts.add(new XmlFact(path, localName, text));
            } else if (DU_EXTENSION_FIELDS.contains(localName)) {
                facts.add(new XmlFact(path, localName, text));
            }
        }

        NodeList children = element.getChildNodes();
        for (int index = 0; index < children.getLength(); index++) {
            Node child = children.item(index);
            if (child instanceof Element childElement) {
                collectFacts(childElement, path, facts);
            }
        }
    }

    private static LoanProfile normalizeProfile(List<XmlFact> facts) {
        String duSpecVersion = firstValue(facts, "AboutVersionIdentifier");
        String loanIdentifier = firstValue(facts, "LoanIdentifier");
        String loanPurpose = normalizeLoanPurpose(firstValue(facts, "LoanPurposeType"));
        String refinanceType = normalizeRefinanceType(firstValue(facts, "RefinanceCashOutDeterminationType"));
        String mortgageType = normalizeMortgageType(firstValue(facts, "MortgageType"));
        String occupancy = normalizeOccupancy(firstValue(facts, "PropertyUsageType"));
        String constructionMethod = normalizeConstructionMethod(firstValue(facts, "ConstructionMethodType"));
        Integer unitCount = parseInteger(firstValue(facts, "FinancedUnitCount"));
        String baseLoanAmount = firstValue(facts, "BaseLoanAmount");
        Boolean propertyInProject = parseBoolean(firstValue(facts, "PropertyInProjectIndicator"));
        Boolean pudIndicator = parseBoolean(firstValue(facts, "PUDIndicator"));
        Integer borrowerCount = parseInteger(firstValue(facts, "BorrowerCount"));
        boolean foreignIncome = parseBooleanOrDefault(firstValue(facts, "ForeignIncomeIndicator"), false);
        boolean seasonalIncome = parseBooleanOrDefault(firstValue(facts, "SeasonalIncomeIndicator"), false);

        List<String> incomeTypes = distinctValues(facts, "IncomeType");
        List<String> assetTypes = distinctValues(facts, "AssetType");
        List<String> liabilityTypes = distinctValues(facts, "LiabilityType");

        return new LoanProfile(
                duSpecVersion,
                loanIdentifier,
                loanPurpose,
                refinanceType,
                mortgageType,
                occupancy,
                constructionMethod,
                unitCount,
                baseLoanAmount,
                propertyInProject,
                pudIndicator,
                borrowerCount,
                foreignIncome,
                seasonalIncome,
                incomeTypes,
                assetTypes,
                liabilityTypes,
                List.copyOf(facts)
        );
    }

    private static String firstValue(List<XmlFact> facts, String field) {
        return facts.stream()
                .filter(fact -> field.equals(fact.field()))
                .map(XmlFact::value)
                .findFirst()
                .orElse(null);
    }

    private static List<String> distinctValues(List<XmlFact> facts, String field) {
        Set<String> values = new LinkedHashSet<>();
        for (XmlFact fact : facts) {
            if (field.equals(fact.field())) {
                values.add(fact.value());
            }
        }
        return List.copyOf(values);
    }

    private static String normalizeLoanPurpose(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return switch (value.trim()) {
            case "Purchase" -> "Purchase";
            case "Refinance" -> "Refinance";
            default -> value.trim();
        };
    }

    private static String normalizeRefinanceType(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return switch (value.trim()) {
            case "LimitedCashOut" -> "LimitedCashOut";
            case "CashOut" -> "CashOut";
            default -> value.trim();
        };
    }

    private static String normalizeMortgageType(String value) {
        if (value == null || value.isBlank()) {
            return "Conventional";
        }
        return switch (value.trim()) {
            case "Conventional", "FHA", "VA" -> value.trim();
            default -> value.trim();
        };
    }

    private static String normalizeOccupancy(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return switch (value.trim()) {
            case "PrimaryResidence" -> "PrimaryResidence";
            case "SecondHome" -> "SecondHome";
            case "Investment" -> "Investment";
            default -> value.trim();
        };
    }

    private static String normalizeConstructionMethod(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return switch (value.trim()) {
            case "SiteBuilt" -> "SiteBuilt";
            case "Manufactured" -> "Manufactured";
            default -> value.trim();
        };
    }

    private static Integer parseInteger(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private static Boolean parseBoolean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return Boolean.parseBoolean(value.trim());
    }

    private static boolean parseBooleanOrDefault(String value, boolean defaultValue) {
        Boolean parsed = parseBoolean(value);
        return parsed == null ? defaultValue : parsed;
    }
}
