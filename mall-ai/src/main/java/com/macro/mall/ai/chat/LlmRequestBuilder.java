package com.macro.mall.ai.chat;

import com.macro.mall.ai.config.AiProperties;
import com.macro.mall.ai.prompt.PromptService;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 统一构造 OpenAI 兼容的 chat/completions 请求体。
 *
 * <p>非流式和流式共用同一份 model / messages / temperature / thinking 配置，
 * 避免两个 Service 各拼一份，后面改 Prompt 时漏改。
 */
@Component
public class LlmRequestBuilder {

    private final AiProperties properties;
    private final PromptService promptService;

    public LlmRequestBuilder(AiProperties properties, PromptService promptService) {
        this.properties = properties;
        this.promptService = promptService;
    }

    public Map<String, Object> build(String message, boolean stream) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", properties.getModel());
        body.put("messages", List.of(
                Map.of("role", "system", "content", promptService.systemPrompt()),
                Map.of("role", "user", "content", message)
        ));
        body.put("temperature", properties.getTemperature());
        body.put("max_tokens", properties.getMaxTokens());
        body.put("stream", stream);

        // DeepSeek 专用：flash 默认开启思考模式，客服场景默认关闭。
        // 其他厂商不发送该字段，避免不兼容。
        if (properties.getBaseUrl().contains("deepseek")) {
            body.put("thinking", Map.of(
                    "type", properties.isThinkingEnabled() ? "enabled" : "disabled"));
        }
        return body;
    }
}
