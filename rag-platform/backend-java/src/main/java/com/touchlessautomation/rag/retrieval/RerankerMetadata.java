package com.touchlessautomation.rag.retrieval;

public record RerankerMetadata(
        boolean enabled,
        boolean used,
        boolean timedOut,
        String model,
        String provider,
        Double elapsedMs
) {
    static RerankerMetadata disabled() {
        return new RerankerMetadata(false, false, false, null, null, null);
    }

    static RerankerMetadata fallback(boolean enabled, boolean timedOut) {
        return new RerankerMetadata(enabled, false, timedOut, null, null, null);
    }

    static RerankerMetadata success(RerankerResponse response) {
        return new RerankerMetadata(
                true,
                true,
                false,
                response.model(),
                response.provider(),
                response.elapsedMs()
        );
    }
}
