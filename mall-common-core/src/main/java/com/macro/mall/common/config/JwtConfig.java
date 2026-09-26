package com.macro.mall.common.config;

import com.macro.mall.common.util.JwtUtil;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * JwtUtil 的 Bean 装配。
 *
 * <p>★ 加 {@code @ConditionalOnProperty} 的原因：只有配置了 {@code jwt.secrets} 的服务
 * （网关、mall-order 这类「验签/签发方」）才会创建这个 Bean ——
 * 其他服务（如 mall-product）没有配密钥，照样能正常启动，不会因为缺配置而启动失败。
 */
@Configuration
@ConditionalOnProperty(prefix = "jwt", name = "secrets")
public class JwtConfig {

    @Bean
    public JwtUtil jwtUtil(JwtProperties jwtProperties) {
        return new JwtUtil(jwtProperties);
    }
}