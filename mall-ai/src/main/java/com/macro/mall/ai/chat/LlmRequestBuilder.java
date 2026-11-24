package com.macro.mall.ai.chat;

import com.macro.mall.ai.config.AiProperties;
import com.macro.mall.ai.memory.ConversationMessage;
import com.macro.mall.ai.prompt.PromptService;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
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
        return build(message, List.of(), "", stream);
    }

    public Map<String, Object> build(String message,
                                     List<ConversationMessage> history,
                                     boolean stream) {
        return build(message, history, "", stream);
    }

    public Map<String, Object> build(String message,
                                     List<ConversationMessage> history,
                                     String ragContext,
                                     boolean stream) {
        String systemPrompt = promptService.systemPrompt();
        if (StringUtils.hasText(ragContext)) {
            systemPrompt = systemPrompt
                    + "\n\n【售后资料】\n" + ragContext
                    + "\n\n【回答约束】\n"
                    + "1. 优先依据以上资料回答，不要编造资料中没有的具体政策、金额或时效。\n"
                    + "2. 资料不足时明确说明不确定，并建议用户转人工客服或查看订单页/商品页。\n"
                    + "3. 引用资料时在句末标注 [1][2]，编号对应资料顺序。\n";
        }

        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", systemPrompt));

        if (history != null) {
            for (ConversationMessage item : history) {
                if (item == null
                        || !StringUtils.hasText(item.role())
                        || !StringUtils.hasText(item.content())) {
                    continue;
                }
                // 历史里只接受 user/assistant，避免把外部 system 内容混进上下文
                if (!"user".equals(item.role()) && !"assistant".equals(item.role())) {
                    continue;
                }
                messages.add(Map.of("role", item.role(), "content", item.content()));
            }
        }

        messages.add(Map.of("role", "user", "content", message));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", properties.getModel());
        body.put("messages", messages);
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
