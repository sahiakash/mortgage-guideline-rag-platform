package com.touchlessautomation.rag.retrieval;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/rag")
class RetrievalController {

    private final RetrievalService retrievalService;

    RetrievalController(RetrievalService retrievalService) {
        this.retrievalService = retrievalService;
    }

    @PostMapping("/retrieve")
    RetrievalResponse retrieve(@RequestBody RetrievalRequest request) {
        return retrievalService.retrieve(request);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException exception) {
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    ResponseEntity<Map<String, String>> serviceUnavailable(IllegalStateException exception) {
        String message = exception.getMessage() == null ? "Retrieval failed" : exception.getMessage();
        if (message.contains("Embedding sidecar")) {
            message = message
                    + ". Ensure rag-reranker is healthy (modelsReady=true) and EMBEDDING_TIMEOUT_MS allows model load.";
        }
        return ResponseEntity
                .status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("error", message));
    }
}
