package com.macro.mall.order;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * 订单服务启动类。
 * <p>
 * 第 1 步只验证「能启动 + 注册进 Nacos」，业务代码在第 4 步从 mall-cloud 迁过来。
 */
@EnableDiscoveryClient
// ★ 开启 Feign 客户端扫描：本服务要调 mall-product 的内部接口取商品/促销数据（拆库后商品表在商品库）
@EnableFeignClients(basePackages = "com.macro.mall")
// ★ scanBasePackages 必须显式写成 com.macro.mall：
//   启动类在 com.macro.mall.order 下，默认只扫这个子包；
//   搬过来的业务代码分布在 com.macro.mall.controller / service / dao / portal.* 下，
//   公共模块（切面、全局异常处理、JwtProperties…）在 com.macro.mall.common 下 —— 都要扫到
@SpringBootApplication(scanBasePackages = "com.macro.mall")
public class MallOrderApplication {

    public static void main(String[] args) {
        SpringApplication.run(MallOrderApplication.class, args);
    }
}