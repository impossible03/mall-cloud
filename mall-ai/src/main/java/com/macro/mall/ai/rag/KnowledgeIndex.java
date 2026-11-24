package com.macro.mall.ai.rag;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 内存向量索引。
 *
 * <p>知识库只有几十块时，启动时全部 embedding 到内存，查询时暴力算 cosine，
 * 比引入 Milvus/pgvector 更适合当前 4G 服务器和演示项目。
 */
@Component
public class KnowledgeIndex {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeIndex.class);

    private final RagProperties properties;
    private final KnowledgeLoader knowledgeLoader;
    private final EmbeddingClient embeddingClient;

    private volatile List<IndexedChunk> chunks = List.of();

    public KnowledgeIndex(RagProperties properties,
                          KnowledgeLoader knowledgeLoader,
                          EmbeddingClient embeddingClient) {
        this.properties = properties;
        this.knowledgeLoader = knowledgeLoader;
        this.embeddingClient = embeddingClient;
    }

    @PostConstruct
    public void init() {
        if (!properties.isEnabled()) {
            log.info("RAG disabled by ai.rag.enabled=false");
            return;
        }

        List<KnowledgeChunk> knowledge = knowledgeLoader.load();
        if (knowledge.isEmpty()) {
            log.warn("RAG index is empty; chat will continue without retrieval");
            return;
        }

        try {
            List<String> texts = knowledge.stream()
                    .map(chunk -> chunk.title() + "\n" + chunk.content())
                    .toList();
            List<float[]> vectors = embeddingClient.embedAll(texts);
            if (vectors.size() != knowledge.size()) {
                throw new IllegalStateException("知识块数量与向量数量不一致");
            }

            List<IndexedChunk> indexed = new ArrayList<>(knowledge.size());
            for (int i = 0; i < knowledge.size(); i++) {
                indexed.add(new IndexedChunk(knowledge.get(i), vectors.get(i)));
            }
            this.chunks = List.copyOf(indexed);

            log.info("RAG index ready: chunks={}, mockEmbedding={}, model={}, topK={}, minScore={}",
                    chunks.size(),
                    properties.getEmbedding().isMock(),
                    properties.getEmbedding().getModel(),
                    properties.getTopK(),
                    properties.getMinScore());
        } catch (Exception e) {
            log.error("RAG index build failed; chat will continue without retrieval", e);
            this.chunks = List.of();
        }
    }

    public List<RetrievedChunk> search(float[] queryVector, int topK, double minScore) {
        if (queryVector == null || queryVector.length == 0 || chunks.isEmpty()) {
            return List.of();
        }

        List<RetrievedChunk> scored = new ArrayList<>();
        for (IndexedChunk chunk : chunks) {
            double score = cosine(queryVector, chunk.vector());
            if (score >= minScore) {
                scored.add(new RetrievedChunk(chunk.chunk(), score));
            }
        }

        scored.sort(Comparator.comparingDouble(RetrievedChunk::score).reversed());
        int limit = Math.min(Math.max(1, topK), scored.size());
        return scored.subList(0, limit);
    }

    public int size() {
        return chunks.size();
    }

    private double cosine(float[] left, float[] right) {
        if (left.length != right.length) {
            return 0;
        }
        double dot = 0;
        double leftNorm = 0;
        double rightNorm = 0;
        for (int i = 0; i < left.length; i++) {
            dot += left[i] * right[i];
            leftNorm += left[i] * left[i];
            rightNorm += right[i] * right[i];
        }
        if (leftNorm == 0 || rightNorm == 0) {
            return 0;
        }
        return dot / (Math.sqrt(leftNorm) * Math.sqrt(rightNorm));
    }

    private record IndexedChunk(KnowledgeChunk chunk, float[] vector) {
    }

    public record RetrievedChunk(KnowledgeChunk chunk, double score) {
    }
}
