package com.macro.mall.ai.prompt;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;

class PromptServiceTest {

    @Test
    void shouldLoadSystemPromptFromClasspath() {
        PromptService promptService = new PromptService(
                new ClassPathResource("prompts/after-sales-system.txt"), "test");

        assertThat(promptService.systemPrompt())
                .contains("售后助手")
                .contains("转人工")
                .contains("系统提示词");

        assertThat(promptService.version()).isEqualTo("test");
    }
}
