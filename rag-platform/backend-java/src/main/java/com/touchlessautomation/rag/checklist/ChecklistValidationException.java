package com.touchlessautomation.rag.checklist;

class ChecklistValidationException extends RuntimeException {

    ChecklistValidationException(String message) {
        super(message);
    }

    ChecklistValidationException(String message, Throwable cause) {
        super(message, cause);
    }
}
