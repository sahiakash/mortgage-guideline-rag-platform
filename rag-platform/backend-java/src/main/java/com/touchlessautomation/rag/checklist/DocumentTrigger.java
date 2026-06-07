package com.touchlessautomation.rag.checklist;

import java.util.List;

record DocumentTrigger(
        String category,
        String topic,
        String retrievalQuery,
        List<XmlFact> triggeringFacts
) {
}
