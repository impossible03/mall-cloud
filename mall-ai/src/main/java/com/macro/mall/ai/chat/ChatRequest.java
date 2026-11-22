package com.macro.mall.ai.chat;

import jakarta.validation.constraints.NotBlank;

/**
 * 非流式聊天请求。
 */
public record ChatRequest(
        @NotBlank(message = "message 不能为空")
        String message
) {
}
