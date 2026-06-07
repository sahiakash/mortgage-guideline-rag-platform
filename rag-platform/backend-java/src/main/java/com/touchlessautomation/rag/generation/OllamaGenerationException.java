package com.touchlessautomation.rag.generation;

class OllamaGenerationException extends RuntimeException {

    private final GenerationFailureCode failureCode;

    OllamaGenerationException(GenerationFailureCode failureCode, String message) {
        super(message);
        this.failureCode = failureCode;
    }

    OllamaGenerationException(GenerationFailureCode failureCode, String message, Throwable cause) {
        super(message, cause);
        this.failureCode = failureCode;
    }

    GenerationFailureCode failureCode() {
        return failureCode;
    }
}
