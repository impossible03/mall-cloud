package com.macro.mall.infrastructure.outbox;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * Outbox 专用线程池。
 *
 * <p>为什么不复用 {@code orderConfirmExecutor}：那个池是给「结算页并行查询」用的，
 * 属于用户请求路径；Outbox 是后台投递任务，两者的负载特征与故障域都不同，
 * 混用会让「结算页变慢」和「消息投递慢」互相影响。
 */
@Configuration
public class OutboxConfig {

    @Bean("outboxExecutor")
    public ThreadPoolTaskExecutor outboxExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(200);
        executor.setKeepAliveSeconds(60);
        executor.setThreadNamePrefix("outbox-");
        // 队列满时由调用线程执行：投递任务不能丢，宁可慢一点
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }
}
