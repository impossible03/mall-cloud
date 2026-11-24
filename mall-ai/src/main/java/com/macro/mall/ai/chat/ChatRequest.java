package com.macro.mall.ai.chat;

import jakarta.validation.constraints.NotBlank;

/**
 * 非流式/流式聊天请求。
 *
 * @param message        用户问题
 * @param conversationId 会话 ID；为空时服务端生成，前端后续请求带回同一个 ID
 */
public record ChatRequest(
        @NotBlank(message = "message 不能为空")
        String message,
        String conversationId
) {
}
