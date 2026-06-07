package com.touchlessautomation.rag.generation;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Map;

@Component
class OllamaClient {

    private final OllamaProperties properties;

    OllamaClient(OllamaProperties properties) {
        this.properties = properties;
    }

    String generate(String prompt) {
        try {
            SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
            requestFactory.setConnectTimeout(properties.timeoutMs());
            requestFactory.setReadTimeout(properties.timeoutMs());

            OllamaGenerateResponse response = RestClient.builder()
                    .baseUrl(properties.baseUrl())
                    .requestFactory(requestFactory)
                    .build()
                    .post()
                    .uri("/api/generate")
                    .body(new OllamaGenerateRequest(
                            properties.model(),
                            prompt,
                            false,
                            Map.of("temperature", properties.temperature())
                    ))
                    .retrieve()
                    .body(OllamaGenerateResponse.class);

            if (response == null || response.response() == null || response.response().isBlank()) {
                throw new OllamaGenerationException(
                        GenerationFailureCode.OLLAMA_GENERATION_FAILED,
                        "Ollama returned an empty response"
                );
            }
            return response.response();
        } catch (RestClientException exception) {
            throw new OllamaGenerationException(
                    GenerationFailureCode.OLLAMA_GENERATION_FAILED,
                    "Ollama generation failed",
                    exception
            );
        }
    }

    String modelName() {
        return properties.model();
    }

    private record OllamaGenerateRequest(
            String model,
            String prompt,
            boolean stream,
            Map<String, Object> options
    ) {
    }

    private record OllamaGenerateResponse(String response) {
    }
}
