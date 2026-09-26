package com.macro.mall.gateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsWebFilter;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * 全局跨域配置（网关统一处理）。
 * <p>
 * 原 mall-admin / mall-portal 各自有一份 {@code GlobalCorsConfig}（Servlet 栈的 CorsFilter），
 * 现在上移到网关 —— 浏览器跨域只在入口处理一次，下游服务不用再管。
 * <p>
 * ⚠️ 网关是 WebFlux 栈：必须用 {@code org.springframework.web.cors.reactive.*} 下的
 * {@code CorsWebFilter}，不能用 Servlet 那套 {@code org.springframework.web.filter.CorsFilter}。
 */
@Configuration
public class GatewayCorsConfig {

    @Bean
    public CorsWebFilter corsWebFilter() {
        CorsConfiguration config = new CorsConfiguration();
        // 允许所有域名（带 credentials 时必须用 Pattern 版本，不能用 addAllowedOrigin("*")）
        config.addAllowedOriginPattern("*");
        config.setAllowCredentials(true);
        config.addAllowedHeader("*");
        config.addAllowedMethod("*");

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource(new PathPatternParser());
        source.registerCorsConfiguration("/**", config);
        return new CorsWebFilter(source);
    }
}