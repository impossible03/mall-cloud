package com.macro.mall.common.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * JWT 配置（网关验签 / 各服务签发共用）。
 *
 * <p>为什么用「密钥列表」而不是单个密钥：
 * 单体里 mall-admin 与 mall-portal 用的是**两套不同的密钥**（各自独立验签），
 * 而网关要同时接待后台与前台两边的 token —— 所以验签时逐个尝试，
 * 签发时用第一个。等 mall-order 接管登录（第 4 步）后收敛成一个密钥即可。
 *
 * <p>用 {@code @ConfigurationProperties} 而不是 {@code @Value}：
 * 属性缺失时不会像 {@code @Value} 那样直接启动失败 —— 这个模块被很多服务复用，
 * 不能要求每个服务都配 jwt。
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "jwt")
public class JwtProperties {

    /** 验签密钥列表：任一通过即视为合法；签发时取第一个 */
    private List<String> secrets = new ArrayList<>();

    /** token 有效期（秒） */
    private Long expiration = 604800L;

    /** token 前缀（Authorization 头里带的开头），如 "Bearer " */
    private String tokenHead = "Bearer ";
}