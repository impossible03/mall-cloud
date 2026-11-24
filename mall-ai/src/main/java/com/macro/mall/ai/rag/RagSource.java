package com.macro.mall.ai.rag;

/**
 * 回答引用的一条资料。
 *
 * @param title  章节标题
 * @param source 来源路径
 * @param score  检索相似度
 */
public record RagSource(String title, String source, double score) {
}
