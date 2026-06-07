package com.touchlessautomation.rag.retrieval;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({EmbeddingProperties.class, RerankerProperties.class})
class RerankerConfig {
}
