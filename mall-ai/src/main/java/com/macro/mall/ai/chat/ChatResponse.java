package com.macro.mall.ai.chat;

/**
 * 非流式聊天响应。
 *
 * @param answer 模型回答
 * @param mock   是否来自 mock 模式，方便前端/测试区分
 */
public record ChatResponse(String answer, boolean mock) {
}
