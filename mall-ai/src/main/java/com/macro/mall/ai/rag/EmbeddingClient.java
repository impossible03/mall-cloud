package com.macro.mall.ai.rag;

import java.util.List;

/**
 * 文本向量化接口。
 *
 * <p>真实实现走 OpenAI 兼容的 /embeddings；mock 实现只用于没有 Key 时跑通链路。
 */
public interface EmbeddingClient {

    List<float[]> embedAll(List<String> texts);

    default float[] embed(String text) {
        List<float[]> vectors = embedAll(List.of(text));
        if (vectors.isEmpty()) {
            throw new IllegalStateException("embedding 返回为空");
        }
        return vectors.get(0);
    }
}
