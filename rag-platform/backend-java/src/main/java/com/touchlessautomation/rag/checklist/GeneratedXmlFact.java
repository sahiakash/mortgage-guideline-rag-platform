package com.touchlessautomation.rag.checklist;

import com.fasterxml.jackson.annotation.JsonProperty;

record GeneratedXmlFact(
        @JsonProperty("xml_field") String xmlField,
        String value
) {
}
