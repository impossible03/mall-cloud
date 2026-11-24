package com.macro.mall.ai.rag;

import java.util.List;

/**
 * 一次检索的结果：拼进 Prompt 的资料文本 + 给前端展示的来源。
 */
public record RagContext(String context, List<RagSource> sources) {

    public RagContext {
        context = context == null ? "" : context;
        sources = sources == null ? List.of() : List.copyOf(sources);
    }

    public static RagContext empty() {
        return new RagContext("", List.of());
    }

    public boolean hasContext() {
        return !context.isBlank() && !sources.isEmpty();
    }
}
