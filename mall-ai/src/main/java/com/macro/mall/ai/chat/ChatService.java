package com.macro.mall.ai.chat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.ai.config.AiProperties;
import com.macro.mall.ai.memory.ConversationMessage;
import com.macro.mall.ai.memory.ConversationService;
import com.macro.mall.ai.rag.RagContext;
import com.macro.mall.ai.rag.RagService;
import com.macro.mall.common.exception.ApiException;
import com.macro.mall.common.util.UserContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;

/**
 * 非流式聊天服务：第一版只负责一次“问题 -> 回答”的模型调用。
 *
 * <p>没有 API Key 或 {@code ai.llm.mock=true} 时返回 mock 文本，
 * 目的不是替代模型，而是让网关、鉴权、Controller、Service 这条链路先跑通。
 */
@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private final RestClient llmRestClient;
    private final AiProperties properties;
    private final LlmRequestBuilder requestBuilder;
    private final ConversationService conversationService;
    private final RagService ragService;
    private final ObjectMapper objectMapper;

    public ChatService(RestClient llmRestClient,
                       AiProperties properties,
                       LlmRequestBuilder requestBuilder,
                       ConversationService conversationService,
                       RagService ragService,
                       ObjectMapper objectMapper) {
        this.llmRestClient = llmRestClient;
        this.properties = properties;
        this.requestBuilder = requestBuilder;
        this.conversationService = conversationService;
        this.ragService = ragService;
        this.objectMapper = objectMapper;
    }

    public ChatResponse chat(ChatRequest request) {
        String user = UserContext.getUserName();
        String conversationId = conversationService.normalizeId(request.conversationId());
        List<ConversationMessage> history = conversationService.load(user, conversationId);
        String message = request.message();
        RagContext rag = ragService.retrieve(message, history);
        log.info("AI chat request, user={}, conversationId={}, historySize={}, ragSources={}, messageLength={}",
                user, conversationId, history.size(), rag.sources().size(), message.length());

        boolean mock = properties.isMock() || !StringUtils.hasText(properties.getApiKey());
        String answer;

        if (mock) {
            log.info("AI chat mock, user={}, conversationId={}, messageLength={}",
                    user, conversationId, message.length());
            answer = "【mock】已收到你的问题：" + message
                    + "。配置 AI_MOCK=false 和 AI_API_KEY 后可接真实模型。";
        } else {
            String raw = callModel(user, message, history, rag.context());
            answer = parseAnswer(user, raw);
        }

        // 只有回答成功才落历史，避免失败请求污染上下文
        conversationService.append(user, conversationId, "user", message);
        conversationService.append(user, conversationId, "assistant", answer);

        return new ChatResponse(answer, mock, conversationId, rag.sources());
    }

    private String callModel(String user,
                             String message,
                             List<ConversationMessage> history,
                             String ragContext) {
        Map<String, Object> body = requestBuilder.build(message, history, ragContext, false);

        try {
            return llmRestClient.post()
                    .uri("/chat/completions")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException e) {
            // 不要把 API Key、完整 Prompt 打进日志
            log.warn("AI model HTTP error, user={}, status={}, body={}",
                    user, e.getStatusCode(), e.getResponseBodyAsString());
            throw new ApiException("AI 服务暂时不可用，请稍后重试");
        } catch (RestClientException e) {
            log.error("AI model call failed, user={}", user, e);
            throw new ApiException("AI 服务暂时不可用，请稍后重试");
        }
    }

    private String parseAnswer(String user, String raw) {
        try {
            JsonNode root = objectMapper.readTree(raw);
            String answer = root.path("choices").path(0).path("message").path("content").asText(null);
            if (!StringUtils.hasText(answer)) {
                log.warn("AI model returned empty answer, user={}, rawLength={}",
                        user, raw == null ? 0 : raw.length());
                throw new ApiException("AI 返回内容为空");
            }
            log.info("AI chat success, user={}, answerLength={}", user, answer.length());
            return answer;
        } catch (JsonProcessingException e) {
            log.error("AI response parse failed, user={}", user, e);
            throw new ApiException("AI 返回格式异常");
        }
    }
}
