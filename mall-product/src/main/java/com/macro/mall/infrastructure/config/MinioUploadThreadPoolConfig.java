package com.macro.mall.infrastructure.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 文件上传专用线程池配置
 * 独立于业务线程池，专用于分片上传任务，避免相互影响
 * Created by macro on 2026/8/22.
 */
@Configuration
public class MinioUploadThreadPoolConfig {

    @Value("${minio.upload.thread-pool.core-pool-size:4}")
    private int corePoolSize;
    @Value("${minio.upload.thread-pool.max-pool-size:8}")
    private int maxPoolSize;
    @Value("${minio.upload.thread-pool.queue-capacity:200}")
    private int queueCapacity;
    @Value("${minio.upload.thread-pool.keep-alive-seconds:60}")
    private int keepAliveSeconds;

    @Bean("minioUploadExecutor")
    public ThreadPoolTaskExecutor minioUploadExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(corePoolSize);
        executor.setMaxPoolSize(maxPoolSize);
        executor.setQueueCapacity(queueCapacity);
        executor.setKeepAliveSeconds(keepAliveSeconds);
        executor.setThreadNamePrefix("minio-upload-");
        // 队列满时由调用线程执行，保证分片任务不丢失
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }
}
