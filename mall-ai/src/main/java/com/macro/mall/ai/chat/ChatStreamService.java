package com.macro.mall.ai.chat;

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
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * SSE 流式聊天服务。
 *
 * <p>用独立线程池执行流式任务，避免占用 Tomcat 请求线程；
 * 客户端断开时 {@link SseEmitter#send} 会抛异常，任务随之结束并关闭上游流。
 */
@Service
public class ChatStreamService {

    private static final Logger log = LoggerFactory.getLogger(ChatStreamService.class);
    private static final long SSE_TIMEOUT_MS = 5 * 60 * 1000L;

    private final HttpClient httpClient;
    private final ExecutorService streamExecutor;
    private final AiProperties properties;
    private final LlmRequestBuilder requestBuilder;
    private final ConversationService conversationService;
    private final RagService ragService;
    private final ObjectMapper objectMapper;

    public ChatStreamService(HttpClient httpClient,
                             @Qualifier("llmStreamExecutor") ExecutorService streamExecutor,
                             AiProperties properties,
                             LlmRequestBuilder requestBuilder,
                             ConversationService conversationService,
                             RagService ragService,
                             ObjectMapper objectMapper) {
        this.httpClient = httpClient;
        this.streamExecutor = streamExecutor;
        this.properties = properties;
        this.requestBuilder = requestBuilder;
        this.conversationService = conversationService;
        this.ragService = ragService;
        this.objectMapper = objectMapper;
    }

    public SseEmitter stream(ChatRequest request) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        String user = UserContext.getUserName();
        String conversationId = conversationService.normalizeId(request.conversationId());
        List<ConversationMessage> history = conversationService.load(user, conversationId);
        String message = request.message();
        RagContext rag = ragService.retrieve(message, history);
        boolean mock = properties.isMock() || !StringUtils.hasText(properties.getApiKey());
        log.info("AI stream request, user={}, conversationId={}, historySize={}, ragSources={}, messageLength={}",
                user, conversationId, history.size(), rag.sources().size(), message.length());

        emitter.onCompletion(() -> log.info("AI stream completed, user={}, conversationId={}",
                user, conversationId));
        emitter.onTimeout(() -> {
            log.warn("AI stream timeout, user={}, conversationId={}", user, conversationId);
            emitter.complete();
        });
        emitter.onError(e -> log.warn("AI stream error, user={}, conversationId={}, message={}",
                user, conversationId, e.getMessage()));

        try {
            streamExecutor.execute(
                    () -> run(emitter, user, message, conversationId, history, rag, mock));
        } catch (RejectedExecutionException e) {
            log.error("AI stream executor rejected, user={}", user, e);
            emitter.completeWithError(new ApiException("AI 服务繁忙，请稍后重试"));
        }
        return emitter;
    }

    private void run(SseEmitter emitter,
                     String user,
                     String message,
                     String conversationId,
                     List<ConversationMessage> history,
                     RagContext rag,
                     boolean mock) {
        try {
            send(emitter, "meta", Map.of(
                    "mock", mock,
                    "model", properties.getModel(),
                    "conversationId", conversationId,
                    "sources", rag.sources()));

            StringBuilder answer = new StringBuilder();
            if (mock) {
                streamMock(emitter, message, answer);
            } else {
                streamModel(emitter, message, history, rag.context(), answer);
            }

            if (answer.length() > 0) {
                conversationService.append(user, conversationId, "user", message);
                conversationService.append(user, conversationId, "assistant", answer.toString());
            }

            send(emitter, "done", Map.of("finishReason", "stop"));
            emitter.complete();
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("AI stream failed, user={}, conversationId={}, message={}",
                    user, conversationId, e.getMessage());
            try {
                send(emitter, "error", Map.of("message", "AI 服务暂时不可用，请稍后重试"));
            } catch (Exception ignored) {
                log.debug("Failed to send SSE error event, user={}", user);
            }
            emitter.complete();
        }
    }

    private void streamMock(SseEmitter emitter, String message, StringBuilder answer) throws Exception {
        String text = "【mock】已收到你的问题：" + message
                + "。配置 AI_MOCK=false 和 AI_API_KEY 后可接真实模型。";

        for (int i = 0; i < text.length(); i += 3) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("AI stream interrupted");
            }
            String delta = text.substring(i, Math.min(i + 3, text.length()));
            answer.append(delta);
            send(emitter, "delta", Map.of("text", delta));
            Thread.sleep(80);
        }
    }

    private void streamModel(SseEmitter emitter,
                             String message,
                             List<ConversationMessage> history,
                             String ragContext,
                             StringBuilder answer) throws Exception {
        Map<String, Object> body = requestBuilder.build(message, history, ragContext, true);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/chat/completions"))
                .timeout(Duration.ofMinutes(5))
                .header("Authorization", "Bearer " + properties.getApiKey())
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                .build();

        HttpResponse<Stream<String>> response =
                httpClient.send(request, HttpResponse.BodyHandlers.ofLines());

        try (Stream<String> lines = response.body()) {
            if (response.statusCode() / 100 != 2) {
                String errorBody = lines.limit(20).collect(Collectors.joining("\n"));
                log.warn("AI stream HTTP error, status={}, body={}", response.statusCode(), errorBody);
                throw new ApiException("AI 服务暂时不可用，请稍后重试");
            }

            Iterator<String> iterator = lines.iterator();
            while (iterator.hasNext()) {
                String line = iterator.next();
                if (!line.startsWith("data:")) {
                    continue;
                }
                String data = line.substring(5).trim();
                if (data.isEmpty()) {
                    continue;
                }
                if ("[DONE]".equals(data)) {
                    break;
                }

                JsonNode root = objectMapper.readTree(data);
                String delta = root.path("choices").path(0).path("delta").path("content").asText(null);
                if (StringUtils.hasText(delta)) {
                    answer.append(delta);
                    send(emitter, "delta", Map.of("text", delta));
                }
            }
        }
    }

    private void send(SseEmitter emitter, String event, Object payload) throws IOException {
        emitter.send(SseEmitter.event()
                .name(event)
                .data(objectMapper.writeValueAsString(payload), MediaType.APPLICATION_JSON));
    }

    private String baseUrl() {
        return properties.getBaseUrl().replaceAll("/+$", "");
    }
}
