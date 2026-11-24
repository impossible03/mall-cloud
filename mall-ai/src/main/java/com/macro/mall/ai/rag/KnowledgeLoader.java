package com.macro.mall.ai.rag;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 读取 classpath 知识库，按 Markdown 的 ## 标题切块。
 *
 * <p>第一版不做 PDF/Word 解析，也不做复杂分块：
 * 一个 ## 章节就是一块，超过 maxChunkChars 再按字符硬切并保留 50 字重叠。
 */
@Component
public class KnowledgeLoader {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeLoader.class);
    private static final int OVERLAP = 50;

    private final ResourceLoader resourceLoader;
    private final RagProperties properties;

    public KnowledgeLoader(ResourceLoader resourceLoader, RagProperties properties) {
        this.resourceLoader = resourceLoader;
        this.properties = properties;
    }

    public List<KnowledgeChunk> load() {
        Resource resource = resourceLoader.getResource(properties.getKnowledgePath());
        if (!resource.exists()) {
            log.warn("RAG knowledge file not found: {}", properties.getKnowledgePath());
            return List.of();
        }

        try {
            String text = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            String[] sections = text.split("(?m)^##\\s+");
            List<KnowledgeChunk> result = new ArrayList<>();

            for (int i = 1; i < sections.length; i++) {
                String section = sections[i].trim();
                if (section.isEmpty()) {
                    continue;
                }

                int lineEnd = section.indexOf('\n');
                String title = lineEnd < 0 ? section : section.substring(0, lineEnd).trim();
                String body = lineEnd < 0 ? "" : section.substring(lineEnd + 1).trim();
                if (title.isEmpty() || body.isEmpty()) {
                    continue;
                }

                List<String> parts = splitBody(body);
                for (int j = 0; j < parts.size(); j++) {
                    String source = "knowledge/after-sales-faq.md#" + title;
                    result.add(new KnowledgeChunk(
                            String.format("faq-%02d-%02d", i, j),
                            title,
                            parts.get(j),
                            source));
                }
            }

            log.info("RAG knowledge loaded: file={}, chunks={}",
                    properties.getKnowledgePath(), result.size());
            return result;
        } catch (Exception e) {
            log.error("RAG knowledge load failed: {}", properties.getKnowledgePath(), e);
            return List.of();
        }
    }

    private List<String> splitBody(String body) {
        int maxChars = Math.max(200, properties.getMaxChunkChars());
        if (body.length() <= maxChars) {
            return List.of(body);
        }

        List<String> chunks = new ArrayList<>();
        int step = Math.max(1, maxChars - OVERLAP);
        for (int start = 0; start < body.length(); start += step) {
            int end = Math.min(start + maxChars, body.length());
            chunks.add(body.substring(start, end).trim());
            if (end == body.length()) {
                break;
            }
        }
        return chunks;
    }
}
