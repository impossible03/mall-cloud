package com.macro.mall.ai.rag;

import com.macro.mall.ai.memory.ConversationMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * RAG 在线检索。
 *
 * <p>流程：问题（多轮时做简单指代扩展）-> embedding -> 内存 cosine -> topK
 * -> 拼成带编号的资料块，交给 LlmRequestBuilder。
 */
@Service
public class RagService {

    private static final Logger log = LoggerFactory.getLogger(RagService.class);
    private static final int MAX_QUERY_CHARS = 500;
    private static final List<String> FOLLOW_UP_PREFIXES = List.of(
            "那", "这", "它", "如果", "还", "那么", "这个", "那个");

    private final RagProperties properties;
    private final KnowledgeIndex knowledgeIndex;
    private final EmbeddingClient embeddingClient;

    public RagService(RagProperties properties,
                      KnowledgeIndex knowledgeIndex,
                      EmbeddingClient embeddingClient) {
        this.properties = properties;
        this.knowledgeIndex = knowledgeIndex;
        this.embeddingClient = embeddingClient;
    }

    public RagContext retrieve(String message, List<ConversationMessage> history) {
        if (!properties.isEnabled() || knowledgeIndex.size() == 0) {
            return RagContext.empty();
        }

        String query = buildQuery(message, history);
        try {
            float[] queryVector = embeddingClient.embed(query);
            List<KnowledgeIndex.RetrievedChunk> hits = knowledgeIndex.search(
                    queryVector, properties.getTopK(), properties.getMinScore());
            if (hits.isEmpty()) {
                log.info("RAG no hit: queryLength={}, topK={}, minScore={}",
                        query.length(), properties.getTopK(), properties.getMinScore());
                return RagContext.empty();
            }

            StringBuilder context = new StringBuilder();
            List<RagSource> sources = new ArrayList<>(hits.size());
            for (int i = 0; i < hits.size(); i++) {
                KnowledgeIndex.RetrievedChunk hit = hits.get(i);
                context.append("【资料").append(i + 1).append("】")
                        .append(hit.chunk().title()).append("\n")
                        .append(hit.chunk().content()).append("\n\n");
                sources.add(new RagSource(
                        hit.chunk().title(),
                        hit.chunk().source(),
                        round(hit.score())));
            }

            log.info("RAG hit: queryLength={}, hits={}, topScore={}",
                    query.length(), hits.size(), round(hits.get(0).score()));
            return new RagContext(context.toString().trim(), sources);
        } catch (Exception e) {
            log.warn("RAG retrieve failed; fallback to plain chat, message={}", e.getMessage());
            return RagContext.empty();
        }
    }

    /**
     * 简单多轮改写：当前句以“那/这/它/如果……”开头时，把上一条用户消息拼进来。
     *
     * <p>这是轻量 heuristic，不额外调模型；真正的 query rewrite 后续再做。
     */
    private String buildQuery(String message, List<ConversationMessage> history) {
        if (!StringUtils.hasText(message)) {
            return "";
        }
        String query = message;
        if (history != null && !history.isEmpty() && startsWithFollowUp(message)) {
            for (int i = history.size() - 1; i >= 0; i--) {
                ConversationMessage item = history.get(i);
                if (item != null
                        && "user".equals(item.role())
                        && StringUtils.hasText(item.content())) {
                    query = item.content() + " " + message;
                    break;
                }
            }
        }
        return query.length() <= MAX_QUERY_CHARS
                ? query
                : query.substring(0, MAX_QUERY_CHARS);
    }

    private boolean startsWithFollowUp(String message) {
        for (String prefix : FOLLOW_UP_PREFIXES) {
            if (message.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private double round(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }
}
