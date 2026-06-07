package com.touchlessautomation.rag;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class HealthController {

    @GetMapping("/api/rag/health")
    Map<String, String> health() {
        return Map.of(
                "service", "rag-backend",
                "status", "UP"
        );
    }
}
