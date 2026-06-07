package com.touchlessautomation.rag.checklist;

public interface ChecklistModelClient {

    String generate(String prompt);

    String modelName();
}
