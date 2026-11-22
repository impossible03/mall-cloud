package com.macro.mall.ai.chat;

import com.macro.mall.common.api.CommonResult;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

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

    public ChatController(ChatService chatService, ChatStreamService chatStreamService) {
        this.chatService = chatService;
        this.chatStreamService = chatStreamService;
    }

    @PostMapping
    public CommonResult<ChatResponse> chat(@Valid @RequestBody ChatRequest request) {
        return CommonResult.success(chatService.chat(request.message()));
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@Valid @RequestBody ChatRequest request) {
        return chatStreamService.stream(request.message());
    }
}
