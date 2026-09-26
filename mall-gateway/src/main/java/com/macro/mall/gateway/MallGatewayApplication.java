package com.macro.mall.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * 网关启动类。
 * <p>
 * 网关不做声明式调用（所以没有 @EnableFeignClients），
 * 它的转发靠 lb:// + LoadBalancer 的运行时解析。
 */
@EnableDiscoveryClient
// ★ scanBasePackages 必须显式写成 com.macro.mall：
//   启动类在 com.macro.mall.gateway 下，默认只扫这个子包，
//   mall-common-core 里的 @Configuration / @Component（BaseRedisConfig、JwtProperties…）就都不会生效
@SpringBootApplication(scanBasePackages = "com.macro.mall")
public class MallGatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(MallGatewayApplication.class, args);
    }
}