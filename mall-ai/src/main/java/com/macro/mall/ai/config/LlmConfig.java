package com.macro.mall.ai.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 非流式大模型调用的 RestClient 配置。
 *
 * <p>第一版先不引 Spring AI，直接用 Spring 6 的 RestClient，
 * 这样能清楚看到 HTTP 请求/响应；接 SSE 或工具调用时再引入 Spring AI。
 */
@Configuration
@EnableConfigurationProperties(AiProperties.class)
public class LlmConfig {

    @Bean
    public RestClient llmRestClient(AiProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(60));

        return RestClient.builder()
                .requestFactory(factory)
                .baseUrl(properties.getBaseUrl().replaceAll("/+$", ""))
                .build();
    }

    /**
     * 流式调用用的 JDK HttpClient：只设置连接超时，读超时交给 SseEmitter 和请求 timeout 控制。
     */
    @Bean
    public HttpClient llmHttpClient() {
        return HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    /**
     * 流式任务专用线程池，避免占用 Tomcat 请求线程。
     */
    @Bean(name = "llmStreamExecutor", destroyMethod = "shutdown")
    public ExecutorService llmStreamExecutor() {
        AtomicInteger seq = new AtomicInteger();
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, "mall-ai-stream-" + seq.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
        return Executors.newFixedThreadPool(4, factory);
    }
}
