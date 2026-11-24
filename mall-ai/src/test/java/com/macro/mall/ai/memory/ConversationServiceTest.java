package com.macro.mall.ai.memory;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConversationServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ListOperations<String, String> listOperations;

    private ConversationService conversationService;

    @BeforeEach
    void setUp() {
        lenient().when(redisTemplate.opsForList()).thenReturn(listOperations);
        conversationService = new ConversationService(redisTemplate, new ObjectMapper());
    }

    @Test
    void shouldLoadHistoryInOrder() {
        when(listOperations.range(contains("ai:conv:test-"), eq(-20L), eq(-1L)))
                .thenReturn(List.of(
                        "{\"role\":\"user\",\"content\":\"什么是 RAG？\"}",
                        "{\"role\":\"assistant\",\"content\":\"检索增强生成。\"}"
                ));

        List<ConversationMessage> messages = conversationService.load("test", "conv-test-1");

        assertThat(messages).containsExactly(
                new ConversationMessage("user", "什么是 RAG？"),
                new ConversationMessage("assistant", "检索增强生成。")
        );
    }

    @Test
    void shouldAppendAndRefreshTtl() {
        conversationService.append("test", "conv-test-1", "user", "什么是 RAG？");

        verify(listOperations).rightPush(contains("ai:conv:test-"), contains("\"role\":\"user\""));
        verify(listOperations).trim(contains("ai:conv:test-"), eq(-20L), eq(-1L));
        verify(redisTemplate).expire(contains("ai:conv:test-"), any(Duration.class));
    }

    @Test
    void shouldNotReadWithoutUser() {
        assertThat(conversationService.load("", "conv-test-1")).isEmpty();
        assertThat(conversationService.load("test", "bad id with space")).isEmpty();
    }

    @Test
    void shouldKeepProvidedSafeConversationId() {
        assertThat(conversationService.normalizeId("conv-abc_123"))
                .isEqualTo("conv-abc_123");
        assertThat(conversationService.normalizeId("bad id with space"))
                .startsWith("conv-");
    }
}
