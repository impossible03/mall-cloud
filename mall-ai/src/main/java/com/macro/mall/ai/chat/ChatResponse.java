package com.macro.mall.ai.chat;

import com.macro.mall.ai.rag.RagSource;

import java.util.List;

/**
 * 非流式聊天响应。
 *
 * @param answer         模型回答
 * @param mock           是否来自 mock 模式，方便前端/测试区分
 * @param conversationId 会话 ID；前端下一次请求必须带回
 * @param sources        RAG 命中的资料；没有命中时为空列表
 */
public record ChatResponse(String answer,
                           boolean mock,
                           String conversationId,
                           List<RagSource> sources) {
}
