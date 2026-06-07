package com.touchlessautomation.rag.checklist;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api/rag")
public class DocumentChecklistController {

    private final DocumentChecklistService documentChecklistService;

    DocumentChecklistController(DocumentChecklistService documentChecklistService) {
        this.documentChecklistService = documentChecklistService;
    }

    @PostMapping(value = "/document-checklist", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    DocumentChecklistResponse checklist(
            @RequestParam("file") MultipartFile file,
            @RequestParam(defaultValue = "Fannie_Mae") String agency,
            @RequestParam(defaultValue = "true") boolean currentOnly,
            @RequestParam(defaultValue = "8") int topK,
            @RequestParam(defaultValue = "true") boolean includeEvidence
    ) {
        DocumentChecklistResponse response = documentChecklistService.generateChecklist(
                file,
                agency,
                currentOnly,
                topK
        );
        if (!includeEvidence) {
            return stripEvidence(response);
        }
        return response;
    }

    private static DocumentChecklistResponse stripEvidence(DocumentChecklistResponse response) {
        return response;
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException exception) {
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    ResponseEntity<Map<String, String>> serviceUnavailable(IllegalStateException exception) {
        String message = exception.getMessage() == null ? "Document checklist failed" : exception.getMessage();
        return ResponseEntity
                .status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("error", message));
    }
}
