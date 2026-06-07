package com.touchlessautomation.rag.retrieval;

import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class QueryEmbeddingService {

    static final int DIMENSION = 1024;

    private final EmbeddingProperties properties;

    public QueryEmbeddingService() {
        this(new EmbeddingProperties());
    }

    @Autowired
    public QueryEmbeddingService(EmbeddingProperties properties) {
        this.properties = properties;
    }

    double[] embed(String text) {
        if ("sidecar".equalsIgnoreCase(properties.provider())) {
            return embedWithSidecar(text);
        }
        return deterministicEmbed(text);
    }

    private double[] embedWithSidecar(String text) {
        try {
            SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
            requestFactory.setConnectTimeout(properties.timeoutMs());
            requestFactory.setReadTimeout(properties.timeoutMs());

            EmbeddingResponse response = RestClient.builder()
                    .baseUrl(properties.baseUrl())
                    .requestFactory(requestFactory)
                    .build()
                    .post()
                    .uri("/embed")
                    .body(Map.of("text", text == null ? "" : text))
                    .retrieve()
                    .body(EmbeddingResponse.class);

            if (response == null || response.embedding() == null || response.embedding().size() != DIMENSION) {
                throw new IllegalStateException("Embedding sidecar returned an invalid vector");
            }
            return response.embedding().stream()
                    .mapToDouble(Double::doubleValue)
                    .toArray();
        } catch (RestClientException exception) {
            throw new IllegalStateException("Embedding sidecar request failed", exception);
        }
    }

    private double[] deterministicEmbed(String text) {
        double[] vector = new double[DIMENSION];
        if (text == null || text.isBlank()) {
            return vector;
        }

        MessageDigest digest = sha256();
        for (String rawToken : text.split("\\s+")) {
            String token = rawToken.strip().toLowerCase(Locale.ROOT);
            if (token.isEmpty()) {
                continue;
            }
            byte[] hash = digest.digest(token.getBytes(StandardCharsets.UTF_8));
            int index = Math.floorMod(ByteBuffer.wrap(hash, 0, 4).order(ByteOrder.BIG_ENDIAN).getInt(), DIMENSION);
            double sign = Byte.toUnsignedInt(hash[4]) % 2 == 0 ? 1.0 : -1.0;
            vector[index] += sign;
            digest.reset();
        }

        normalize(vector);
        return vector;
    }

    public String providerName() {
        return properties.provider();
    }

    public String modelName() {
        return properties.model();
    }

    String toVectorLiteral(double[] vector) {
        StringBuilder literal = new StringBuilder("[");
        for (int index = 0; index < vector.length; index++) {
            if (index > 0) {
                literal.append(',');
            }
            literal.append(vector[index]);
        }
        literal.append(']');
        return literal.toString();
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 digest is unavailable", exception);
        }
    }

    private static void normalize(double[] vector) {
        double sum = 0.0;
        for (double value : vector) {
            sum += value * value;
        }

        double norm = Math.sqrt(sum);
        if (norm == 0.0) {
            return;
        }

        for (int index = 0; index < vector.length; index++) {
            vector[index] = Math.round((vector[index] / norm) * 100_000_000.0) / 100_000_000.0;
        }
    }

    private record EmbeddingResponse(
            String model,
            String provider,
            List<Double> embedding
    ) {
    }
}
