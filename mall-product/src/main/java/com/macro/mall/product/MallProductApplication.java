package com.macro.mall.product;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * 商品服务启动类。
 * <p>
 * 第 1 步只验证「能启动 + 注册进 Nacos」，业务代码在第 3 步从 mall-cloud 迁过来。
 */
@EnableDiscoveryClient
// ★ scanBasePackages 必须显式写成 com.macro.mall：
//   启动类在 com.macro.mall.product 下，默认只扫这个子包；
//   而搬过来的业务代码在 com.macro.mall.controller / service / dao / portal 下，
//   mall-common-web 里的切面、异常处理器也在 com.macro.mall.common 下 —— 都扫不到。
@SpringBootApplication(scanBasePackages = "com.macro.mall")
public class MallProductApplication {

    public static void main(String[] args) {
        SpringApplication.run(MallProductApplication.class, args);
    }
}