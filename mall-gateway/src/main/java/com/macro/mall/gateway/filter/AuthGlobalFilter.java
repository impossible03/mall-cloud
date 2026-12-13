package com.macro.mall.gateway.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.common.api.CommonResult;
import com.macro.mall.common.api.ResultCode;
import com.macro.mall.common.config.JwtProperties;
import com.macro.mall.common.util.JwtUtil;
import com.macro.mall.gateway.config.IgnoreUrlsConfig;
import io.jsonwebtoken.Claims;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.PathMatcher;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;

/**
 * 统一鉴权过滤器（网关的核心职责之一）。
 *
 * <p>
 * 三个职责：
 * <ol>
 * <li>白名单放行</li>
 * <li>校验 Token（签名 + 过期时间）—— 用 mall-common-core 的 {@link JwtUtil}</li>
 * <li>校验通过后，把用户信息塞进请求头透传给下游</li>
 * </ol>
 *
 * <p>
 * ⚠️ 信任边界：{@code X-User-Name} 这类透传头**没有防伪能力** —— 谁能直连
 * mall-product:8081 / mall-order:8082，谁就能伪造任意身份绕过网关。
 * 所以生产环境必须做到「后端端口不对外暴露」（K8s 用 ClusterIP、Docker 不映射后端端口）。
 * 这里用 {@code set} 而不是 {@code add}，只是防止客户端伪造同名头。
 *
 * <p>
 * ⚠️ 原 mall-security 的鉴权是 Servlet 栈（Spring Security 过滤器链 +
 * AccessDecisionManager），
 * 网关是 WebFlux 栈，**不能复用** —— 所以这里手写 GlobalFilter，
 * 同时只做「认证」；「鉴权（动态 RBAC 权限）」留到后面单独加（网关读 Redis 的那套）。
 */
@Component
public class AuthGlobalFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(AuthGlobalFilter.class);

    /** 透传给下游的用户信息头 */
    public static final String HEADER_USER_NAME = "X-User-Name";
    /** ★ 用户类型（admin / member）—— 合并服务后前后台共用密钥，靠它区分身份 */
    public static final String HEADER_USER_TYPE = "X-User-Type";

    private final IgnoreUrlsConfig ignoreUrlsConfig;
    private final JwtProperties jwtProperties;
    private final JwtUtil jwtUtil;
    private final ObjectMapper objectMapper;
    private final PathMatcher pathMatcher = new AntPathMatcher();

    public AuthGlobalFilter(IgnoreUrlsConfig ignoreUrlsConfig,
            JwtProperties jwtProperties,
            ObjectMapper objectMapper) {
        this.ignoreUrlsConfig = ignoreUrlsConfig;
        this.jwtProperties = jwtProperties;
        this.objectMapper = objectMapper;
        this.jwtUtil = new JwtUtil(jwtProperties);
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getURI().getPath();

        // ① CORS 预检请求放行（浏览器不带 token；跨域响应头由 GatewayCorsConfig 负责）
        if (HttpMethod.OPTIONS.equals(request.getMethod())) {
            return chain.filter(exchange);
        }

        // ② 白名单放行（Ant 风格匹配，与单体 secure.ignored.urls 的写法一致）
        // 注：白名单路径**不会**注入 X-User-Name。如果将来有「可选登录」场景
        // （比如商品详情页判断「我有没有收藏过」），这里要改成「带 token 就解析注入、不带也放行」。
        for (String pattern : ignoreUrlsConfig.getUrls()) {
            if (pathMatcher.match(pattern, path)) {
                return chain.filter(exchange);
            }
        }

        // ③ 取 token（Authorization: Bearer xxx）
        String tokenHead = jwtProperties.getTokenHead();
        String authHeader = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith(tokenHead)) {
            return unauthorized(exchange, "未登录或 token 无效");
        }
        String token = authHeader.substring(tokenHead.length());

        // ④ 验签 + 校验过期
        Claims claims = jwtUtil.parse(token);
        if (claims == null) {
            return unauthorized(exchange, "token 无效或已过期");
        }

        // ⑤ 校验通过：把用户信息放进请求头透传给下游（★ set 覆盖，防客户端伪造）
        String username = claims.getSubject();
        String userType = claims.get(JwtUtil.CLAIM_KEY_USER_TYPE, String.class);
        // ★ 类型必须在 Auth 层收口：旧 token / 伪造类型不能进入 RBAC 后再被当成“会员”
        if (!JwtUtil.USER_TYPE_ADMIN.equals(userType)
                && !JwtUtil.USER_TYPE_MEMBER.equals(userType)) {
            log.warn("[auth] 拒绝访问 path={} 原因=非法用户类型 type={}", path, userType);
            return unauthorized(exchange, "token 用户类型无效，请重新登录");
        }
        log.debug("[auth] 放行 user={} type={} path={}", username, userType, path);
        ServerHttpRequest newRequest = request.mutate()
                .headers(headers -> {
                    headers.set(HEADER_USER_NAME, username);
                    // ★ Auth 已保证类型合法，这里直接透传给 RbacGlobalFilter 与下游服务
                    headers.set(HEADER_USER_TYPE, userType);
                })
                .build();
        return chain.filter(exchange.mutate().request(newRequest).build());
    }

    /** 统一返回 401，响应体与业务接口同构：{code, message, data} */
    private Mono<Void> unauthorized(ServerWebExchange exchange, String message) {
        log.warn("[auth] 拒绝访问 path={} 原因={}", exchange.getRequest().getURI().getPath(), message);
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

        byte[] body;
        try {
            // 用 failed(errorCode, message) 而不是 unauthorized(data)：后者会把参数塞进 data，没法带自定义消息
            body = objectMapper.writeValueAsBytes(CommonResult.failed(ResultCode.UNAUTHORIZED, message));
        } catch (JsonProcessingException e) {
            // 理论上不会发生（CommonResult 是标准 POJO）—— 兜底避免 401 变成 500
            body = "{\"code\":401,\"message\":\"unauthorized\"}".getBytes(StandardCharsets.UTF_8);
        }
        DataBuffer buffer = response.bufferFactory().wrap(body);
        return response.writeWith(Mono.just(buffer));
    }

    /**
     * 排在路由转发之前执行（负值即早于 gateway 自带的 RouteToRequestUrl / NettyRouting 等过滤器）。
     * 没配 StripPrefix，所以不存在「原始路径 vs 剥前缀后的路径」的歧义。
     */
    @Override
    public int getOrder() {
        return -100;
    }
}
