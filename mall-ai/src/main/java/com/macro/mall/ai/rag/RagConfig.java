package com.macro.mall.ai.rag;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

/**
 * RAG 的 embedding 客户端选择。
 *
 * <p>mock 或没有 Key 时使用确定性 mock，保证应用能启动、链路能测；
 * 配置真实 Key 后自动切 OpenAI 兼容的 /embeddings。
 */
@Configuration
@EnableConfigurationProperties(RagProperties.class)
public class RagConfig {

    private static final Logger log = LoggerFactory.getLogger(RagConfig.class);

    @Bean
    public EmbeddingClient embeddingClient(RagProperties properties, ObjectMapper objectMapper) {
        RagProperties.Embedding embedding = properties.getEmbedding();

        if (embedding.isMock() || !StringUtils.hasText(embedding.getApiKey())) {
            log.warn("RAG embedding is MOCK: mock={}, apiKeyPresent={}. "
                            + "This only verifies the pipeline, not semantic retrieval.",
                    embedding.isMock(), StringUtils.hasText(embedding.getApiKey()));
            return new MockEmbeddingClient(embedding.getDimensions());
        }

        log.info("RAG embedding provider={}, model={}, batchSize={}",
                embedding.getBaseUrl(), embedding.getModel(), embedding.getBatchSize());
        return new OpenAiEmbeddingClient(embedding, objectMapper);
    }
}
