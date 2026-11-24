package com.macro.mall.ai.rag;

import com.macro.mall.ai.memory.ConversationMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RagServiceTest {

    @Mock
    private KnowledgeIndex knowledgeIndex;

    @Mock
    private EmbeddingClient embeddingClient;

    private RagService ragService;

    @BeforeEach
    void setUp() {
        RagProperties properties = new RagProperties();
        properties.setTopK(1);
        properties.setMinScore(0.1);
        ragService = new RagService(properties, knowledgeIndex, embeddingClient);
    }

    @Test
    void shouldRewriteFollowUpWithPreviousUserMessage() {
        when(knowledgeIndex.size()).thenReturn(1);
        when(embeddingClient.embed(any())).thenReturn(new float[]{1f});
        when(knowledgeIndex.search(any(float[].class), anyInt(), anyDouble()))
                .thenReturn(List.of(new KnowledgeIndex.RetrievedChunk(
                        new KnowledgeChunk("faq-01", "生鲜商品可以退吗", "生鲜商品一般不支持七天无理由。",
                                "knowledge/after-sales-faq.md#生鲜商品可以退吗"),
                        0.9)));

        RagContext context = ragService.retrieve(
                "那如果变质了呢？",
                List.of(new ConversationMessage("user", "生鲜商品可以退吗？")));

        verify(embeddingClient).embed("生鲜商品可以退吗？ 那如果变质了呢？");
        assertThat(context.sources()).hasSize(1);
        assertThat(context.sources().get(0).title()).isEqualTo("生鲜商品可以退吗");
        assertThat(context.context()).contains("【资料1】");
    }
}
