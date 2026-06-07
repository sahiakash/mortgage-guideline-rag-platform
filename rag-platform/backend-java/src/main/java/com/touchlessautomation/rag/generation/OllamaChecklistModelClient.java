package com.touchlessautomation.rag.generation;

import com.touchlessautomation.rag.checklist.ChecklistModelClient;
import org.springframework.stereotype.Component;

@Component
class OllamaChecklistModelClient implements ChecklistModelClient {

    private final OllamaClient ollamaClient;

    OllamaChecklistModelClient(OllamaClient ollamaClient) {
        this.ollamaClient = ollamaClient;
    }

    @Override
    public String generate(String prompt) {
        return ollamaClient.generate(prompt);
    }

    @Override
    public String modelName() {
        return ollamaClient.modelName();
    }
}
