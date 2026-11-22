package com.macro.mall.ai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * AI 应用服务启动类。
 *
 * <p>定位：跨订单/商品/搜索的 AI 编排层，不直接访问它们的数据库，
 * 只通过 Feign 调各服务暴露的 {@code /internal/**} 只读接口。
 *
 * <p>{@code scanBasePackages = "com.macro.mall"} 与 mall-order / mall-product 保持一致，
 * 这样 mall-common-web 里的全局异常处理、Web 日志切面等公共组件才能被扫描到。
 */
@EnableDiscoveryClient
@EnableFeignClients(basePackages = "com.macro.mall")
@SpringBootApplication(scanBasePackages = "com.macro.mall")
public class AiApplication {

    public static void main(String[] args) {
        SpringApplication.run(AiApplication.class, args);
    }
}
