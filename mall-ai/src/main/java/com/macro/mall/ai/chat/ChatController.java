package com.macro.mall.ai.chat;

import com.macro.mall.ai.memory.ConversationMessage;
import com.macro.mall.ai.memory.ConversationService;
import com.macro.mall.common.api.CommonResult;
import com.macro.mall.common.util.UserContext;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * 聊天接口：非流式 + SSE 流式。
 *
 * <p>路径故意带 {@code /ai} 前缀：网关没有配置 StripPrefix，
 * 下游 Controller 必须自己保留完整路径，和 /product/**、/order/** 的约定一致。
 */
@RestController
@RequestMapping("/ai/chat")
public class ChatController {

    private final ChatService chatService;
    private final ChatStreamService chatStreamService;
    private final ConversationService conversationService;

    public ChatController(ChatService chatService,
                          ChatStreamService chatStreamService,
                          ConversationService conversationService) {
        this.chatService = chatService;
        this.chatStreamService = chatStreamService;
        this.conversationService = conversationService;
    }

    /**
     * 读取当前用户自己的历史；别人的 conversationId 查不到。
     */
    @GetMapping("/history")
    public CommonResult<List<ConversationMessage>> history(
            @RequestParam String conversationId) {
        String user = UserContext.getUserName();
        if (!StringUtils.hasText(user)) {
            return CommonResult.success(List.of());
        }
        return CommonResult.success(conversationService.load(user, conversationId));
    }

    @PostMapping
    public CommonResult<ChatResponse> chat(@Valid @RequestBody ChatRequest request) {
        return CommonResult.success(chatService.chat(request));
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@Valid @RequestBody ChatRequest request) {
        return chatStreamService.stream(request);
    }
}
