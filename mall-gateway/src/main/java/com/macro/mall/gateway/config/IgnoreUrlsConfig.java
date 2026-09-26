package com.macro.mall.gateway.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 鉴权白名单配置（沿用单体已有的 {@code secure.ignored.urls} 前缀，方便直接搬配置）。
 * <p>
 * 注意：网关的 GlobalFilter 不是 Spring Security 的过滤器链，
 * 这里只是一个普通的配置绑定类，由 {@code AuthGlobalFilter} 读取。
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "secure.ignored")
public class IgnoreUrlsConfig {

    /** 不需要登录即可访问的路径（Ant 风格，支持 /** 通配） */
    private List<String> urls = new ArrayList<>();
}