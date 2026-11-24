package com.macro.mall.ai.rag;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class KnowledgeLoaderTest {

    @Test
    void shouldLoadFaqSections() {
        RagProperties properties = new RagProperties();
        KnowledgeLoader loader = new KnowledgeLoader(new DefaultResourceLoader(), properties);

        List<KnowledgeChunk> chunks = loader.load();

        assertThat(chunks).hasSize(20);
        assertThat(chunks)
                .extracting(KnowledgeChunk::title)
                .contains("生鲜商品可以退吗", "退货运费谁出", "七天无理由从哪天开始算");
        assertThat(chunks)
                .allSatisfy(chunk -> {
                    assertThat(chunk.content()).isNotBlank();
                    assertThat(chunk.source()).startsWith("knowledge/after-sales-faq.md#");
                });
    }
}
