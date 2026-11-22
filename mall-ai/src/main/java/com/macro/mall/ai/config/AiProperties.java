package com.macro.mall.ai.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 大模型调用配置。
 *
 * <p>所有配置都从环境变量读取，不把 API Key 写进仓库：
 * <pre>
 * AI_MOCK=true          先用 mock 跑通链路
 * AI_MOCK=false         接真实模型
 * AI_API_KEY=sk-xxx
 * AI_BASE_URL=https://api.deepseek.com
 * AI_MODEL=deepseek-flash
 * </pre>
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "ai.llm")
public class AiProperties {

    /** OpenAI 兼容接口的 base URL，不要带 /chat/completions */
    private String baseUrl = "https://api.deepseek.com";

    /** 模型 API Key；为空时自动走 mock */
    private String apiKey = "";

    /** 模型名 */
    private String model = "deepseek-flash";

    /** 是否强制使用 mock；默认 true，方便没有 Key 时先测链路 */
    private boolean mock = true;

    /** 温度：RAG/售后问答建议 0~0.3 */
    private double temperature = 0.2;

    /** 最大输出 token */
    private int maxTokens = 800;

    /**
     * 是否开启 DeepSeek 思考模式。
     *
     * <p>客服问答默认关闭：flash 默认开启思考模式，会先输出 reasoning_content，
     * 延迟和 token 成本都更高；关闭后直接用 content 回答。
     */
    private boolean thinkingEnabled = false;
}
