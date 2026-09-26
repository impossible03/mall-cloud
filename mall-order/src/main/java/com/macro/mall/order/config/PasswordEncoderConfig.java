package com.macro.mall.order.config;

import com.macro.mall.common.config.JwtProperties;
import com.macro.mall.common.util.JwtUtil;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 本服务的鉴权相关 Bean（替代单体里 mall-security 的 CommonSecurityConfig）。
 *
 * <p>微服务里**只保留两件事**：
 * <ol>
 *   <li>密码校验能力（登录 / 注册 / 改密）：{@code passwordEncoder.matches() / encode()}</li>
 *   <li>JWT 签发：{@code jwtUtil.generateToken(username)} —— 签出来的 token 由网关验签</li>
 * </ol>
 *
 * <p>★ 依赖上只引 {@code spring-security-crypto} 这一个小包（提供 BCryptPasswordEncoder），
 * **绝不引 spring-boot-starter-security** —— 后者会带出整套过滤器链自动配置，
 * 让服务变成"默认所有接口都要登录"，与「鉴权在网关」的架构直接冲突。
 */
@Configuration
public class PasswordEncoderConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}