package com.macro.mall.ai.rag;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * RAG 配置。
 *
 * <p>第一版知识库放在 classpath，启动时切块并建立内存索引；
 * embedding 支持 OpenAI 兼容接口，没配 Key 时用 mock 跑通链路。
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "ai.rag")
public class RagProperties {

    /** 是否启用 RAG；关闭后退化为普通聊天 */
    private boolean enabled = true;

    /** classpath 知识库路径 */
    private String knowledgePath = "classpath:knowledge/after-sales-faq.md";

    /** 每次取最相关的几块 */
    private int topK = 3;

    /** 低于该余弦相似度不送模型 */
    private double minScore = 0.5;

    /** 单块最大字符数 */
    private int maxChunkChars = 800;

    private Embedding embedding = new Embedding();

    @Getter
    @Setter
    public static class Embedding {

        /** OpenAI 兼容 base URL，不要带 /embeddings */
        private String baseUrl = "https://api.siliconflow.cn/v1";

        /** embedding API Key；为空时自动 mock */
        private String apiKey = "";

        /** embedding 模型名 */
        private String model = "BAAI/bge-m3";

        /** 是否强制 mock；真实语义检索要设为 false */
        private boolean mock = true;

        /** 批量 embedding 的批大小 */
        private int batchSize = 16;

        /** mock 向量维度；真实模型以接口返回为准 */
        private int dimensions = 1024;
    }
}
