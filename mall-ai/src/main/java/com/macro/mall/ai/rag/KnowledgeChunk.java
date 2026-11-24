package com.macro.mall.ai.rag;

/**
 * 知识库中的一块文本。
 *
 * @param id      稳定 ID
 * @param title   章节标题
 * @param content 正文
 * @param source  来源，用于回答引用
 */
public record KnowledgeChunk(String id, String title, String content, String source) {
}
