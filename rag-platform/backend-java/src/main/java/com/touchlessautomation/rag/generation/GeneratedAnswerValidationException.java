package com.touchlessautomation.rag.generation;

class GeneratedAnswerValidationException extends RuntimeException {

    private final GenerationFailureCode failureCode;

    GeneratedAnswerValidationException(GenerationFailureCode failureCode, String message) {
        super(message);
        this.failureCode = failureCode;
    }

    GeneratedAnswerValidationException(GenerationFailureCode failureCode, String message, Throwable cause) {
        super(message, cause);
        this.failureCode = failureCode;
    }

    GenerationFailureCode failureCode() {
        return failureCode;
    }
}
