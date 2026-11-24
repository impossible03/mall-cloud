package com.macro.mall.ai.rag;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * OpenAI 兼容的 embedding 客户端。
 *
 * <p>请求：
 * <pre>
 * POST {baseUrl}/embeddings
 * {"model":"BAAI/bge-m3","input":["文本1","文本2"]}
 * </pre>
 *
 * <p>响应取 {@code data[i].embedding}，顺序与输入一致。
 */
public class OpenAiEmbeddingClient implements EmbeddingClient {

    private static final Logger log = LoggerFactory.getLogger(OpenAiEmbeddingClient.class);

    private final RagProperties.Embedding properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public OpenAiEmbeddingClient(RagProperties.Embedding properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(30));

        this.restClient = RestClient.builder()
                .requestFactory(factory)
                .baseUrl(properties.getBaseUrl().replaceAll("/+$", ""))
                .build();
    }

    @Override
    public List<float[]> embedAll(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }

        int batchSize = Math.max(1, properties.getBatchSize());
        List<float[]> result = new ArrayList<>(texts.size());

        for (int from = 0; from < texts.size(); from += batchSize) {
            int to = Math.min(from + batchSize, texts.size());
            result.addAll(embedBatch(texts.subList(from, to)));
        }
        return result;
    }

    private List<float[]> embedBatch(List<String> batch) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", properties.getModel());
        body.put("input", batch);

        String raw;
        try {
            raw = restClient.post()
                    .uri("/embeddings")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException e) {
            log.warn("Embedding HTTP error, status={}, body={}",
                    e.getStatusCode(), truncate(e.getResponseBodyAsString()));
            throw new IllegalStateException("embedding 服务返回异常", e);
        } catch (RestClientException e) {
            log.error("Embedding call failed", e);
            throw new IllegalStateException("embedding 服务不可用", e);
        }

        try {
            JsonNode data = objectMapper.readTree(raw).path("data");
            if (!data.isArray() || data.size() != batch.size()) {
                throw new IllegalStateException("embedding 返回数量不匹配");
            }

            List<float[]> vectors = new ArrayList<>(batch.size());
            for (JsonNode item : data) {
                JsonNode embedding = item.path("embedding");
                if (!embedding.isArray() || embedding.isEmpty()) {
                    throw new IllegalStateException("embedding 向量为空");
                }
                float[] vector = new float[embedding.size()];
                for (int i = 0; i < embedding.size(); i++) {
                    vector[i] = (float) embedding.get(i).asDouble();
                }
                vectors.add(vector);
            }
            return vectors;
        } catch (Exception e) {
            log.error("Embedding response parse failed, raw={}", truncate(raw));
            throw new IllegalStateException("embedding 返回格式异常", e);
        }
    }

    private String truncate(String value) {
        if (value == null) {
            return "";
        }
        return value.length() <= 500 ? value : value.substring(0, 500);
    }
}
