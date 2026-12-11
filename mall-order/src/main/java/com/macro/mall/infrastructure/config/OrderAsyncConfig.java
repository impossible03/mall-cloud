package com.macro.mall.infrastructure.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 订单确认页异步查询线程池
 * 只读数据并行预加载，限流保护数据库，避免与业务默认线程池互相影响
 * Created by macro on 2026/8/22.
 */
@Configuration
public class OrderAsyncConfig {

    @Bean("orderConfirmExecutor")
    public ThreadPoolTaskExecutor orderConfirmExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(50);
        executor.setKeepAliveSeconds(60);
        executor.setThreadNamePrefix("order-confirm-");
        // 队列满时由调用线程执行，防止任务丢失
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }
}
