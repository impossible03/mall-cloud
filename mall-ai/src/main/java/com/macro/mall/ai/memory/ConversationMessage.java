package com.macro.mall.ai.memory;

/**
 * 会话中的一条消息。
 *
 * <p>只存 user / assistant，不存 system；system Prompt 每次请求重新加载。
 */
public record ConversationMessage(String role, String content) {
}
