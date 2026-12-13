package com.macro.mall.gateway.filter;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.PathMatcher;
import org.springframework.web.server.ServerWebExchange;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.common.api.CommonResult;
import com.macro.mall.common.api.ResultCode;
import com.macro.mall.common.constant.RbacCacheKeys;
import com.macro.mall.common.util.JwtUtil;
import com.macro.mall.gateway.config.IgnoreUrlsConfig;
import com.macro.mall.gateway.config.RbacProperties;

import reactor.core.publisher.Mono;

/**
 * 动态 RBAC 鉴权过滤器 —— 单体 {@code DynamicSecurityFilter} 的 WebFlux 版。
 *
 * <h3>单体是怎么做的（本类的对照物）</h3>
 * 
 * <pre>
 * DynamicSecurityFilter.doFilter → beforeInvocation
 *   ├─ DynamicSecurityMetadataSource.getAttributes(path)
 *   │    在【全局资源表】里 Ant 匹配出该 path 需要的权限（可能多个）
 *   ├─ DynamicAccessDecisionManager.decide(需要的权限, 用户拥有的权限)
 *   │    需要集合为空 → 放行（★ 未配置资源即放行）
 *   │    任一 "id:name" 命中 → 放行；否则 403
 *   └─ 数据来源：MallSecurityConfig.dynamicSecurityService()（内存 Map）+
 *                AdminUserDetails.getAuthorities()（该用户的资源列表）
 * </pre>
 *
 * <h3>微服务版的三点变化</h3>
 * <ol>
 * <li><b>数据来自 Redis</b>（{@code mall-order} 用 {@code RbacDataPublisher} 发布）——
 * 因为网关不查库、多实例无法用内存 Map；</li>
 * <li><b>用户身份来自请求头</b>（{@link AuthGlobalFilter} 验签后注入的 {@code X-User-Name}），
 * 不再有 {@code SecurityContext}；</li>
 * <li><b>额外加了前后台隔离</b>（{@link RbacProperties}）—— 单体靠两套密钥天然隔离，
 * 合并服务后必须显式判断，否则会员 token 能打后台接口。</li>
 * </ol>
 *
 * <h3>判定顺序</h3>
 *
 * <pre>
 * ① OPTIONS / 白名单                   → 放行（与 AuthGlobalFilter 一致）
 * ② adminOnlyUrls 且不是 admin         → 403（前后台隔离·黑名单）
 * ③ 不是 admin（前台会员）：
 *      memberAllowedUrls 命中          → 放行（★ 正向允许清单）
 *      否则                            → 403
 * ④ admin → 【fail-safe】资源表未发布？ → 403（见 RbacCacheKeys.RESOURCE_MAP_PUBLISHED）
 *           → 全局资源表匹配 path → needed
 *      needed 为空                     → 放行（未配置资源即放行，★ 与单体语义一致）
 * ⑤ needed ∩ 该 admin 的权限 ≠ ∅       → 放行
 * ⑥ 否则                              → 403
 * </pre>
 *
 * <h3>★ 为什么前台会员要用「正向允许清单」</h3>
 * 单体里动态权限**只在 mall-admin 生效**：{@code DynamicSecurityFilter} 的 Bean 上有
 * {@code @ConditionalOnBean(name = "dynamicSecurityService")}，而 mall-portal 的
 * {@code MallSecurityConfig} 只提供了 {@code userDetailsService}（会员登录用），
 * **没有** {@code dynamicSecurityService} → 前台门户**从不做 RBAC**。
 *
 * <p>
 * 但合并成 mall-order 后，同一 URL 前缀下前后台接口是**混在一起**的，靠路径无法区分：
 *
 * <pre>
 *   /order/list          → 后台「订单列表」（需要 8: 订单管理）
 *   /order/generateOrder → 前台「下单」（不需要任何权限）
 * </pre>
 *
 * <p>
 * 所以必须靠 {@code userType} 分流：admin → 走 RBAC；member → 走**允许清单**。
 *
 * <p>
 * ⚠️ 注意会员侧不能用"直接放行"：那样会员 token 就能读 {@code /product/list}、
 * {@code /order/list} 这类后台接口（服务侧已无任何权限校验）。也不能用"登记后台接口"
 * 的负面清单 —— 漏登记一项就是漏一个洞。用正向清单后，**新增后台接口默认对会员拒绝**。
 *
 * <p>
 * 残留代价：漏登记一个**前台**接口会挡住正常的会员调用，所以清单必须来自
 * portal 包 Controller 的实扫结果（见 {@code secure.rbac.member-allowed-urls} 注释）。
 */
@Component
public class RbacGlobalFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(RbacGlobalFilter.class);

    private final IgnoreUrlsConfig ignoreUrlsConfig;
    private final RbacProperties rbacProperties;
    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;
    private final PathMatcher pathMatcher = new AntPathMatcher();

    public RbacGlobalFilter(IgnoreUrlsConfig ignoreUrlsConfig,
            RbacProperties rbacProperties,
            StringRedisTemplate stringRedisTemplate,
            ObjectMapper objectMapper) {
        this.ignoreUrlsConfig = ignoreUrlsConfig;
        this.rbacProperties = rbacProperties;
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getURI().getPath();

        // ① OPTIONS 预检 + 白名单放行（与 AuthGlobalFilter 判定保持一致）
        if (HttpMethod.OPTIONS.equals(request.getMethod())) {
            return chain.filter(exchange);
        }
        for (String pattern : ignoreUrlsConfig.getUrls()) {
            if (pathMatcher.match(pattern, path)) {
                return chain.filter(exchange);
            }
        }

        // 身份由 AuthGlobalFilter 验签后注入（非白名单路径必然已通过认证）
        String username = request.getHeaders().getFirst(AuthGlobalFilter.HEADER_USER_NAME);
        String userType = request.getHeaders().getFirst(AuthGlobalFilter.HEADER_USER_TYPE);
        if (username == null) {
            return forbidden(exchange, "未登录或 token 无效");
        }

        // ② ★ 前后台隔离：adminOnlyUrls 只允许后台管理员
        for (String pattern : rbacProperties.getAdminOnlyUrls()) {
            if (pathMatcher.match(pattern, path) && !JwtUtil.USER_TYPE_ADMIN.equals(userType)) {
                log.warn("[rbac] 拒绝（非后台管理员）user={} type={} path={}", username, userType, path);
                return forbidden(exchange, "该接口仅后台管理员可访问");
            }
        }

        // ③ ★ 前台会员：走「正向允许清单」——只允许访问清单内的前台接口
        // （为什么不直接放行：会员 token 也能过网关验签，直接放行就能读 /product/list、
        // /order/list 这类后台接口；详见类注释）
        if (!JwtUtil.USER_TYPE_ADMIN.equals(userType)) {
            if (!JwtUtil.USER_TYPE_MEMBER.equals(userType)) {
                log.warn("[rbac] 拒绝（未知用户类型）user={} type={} path={}", username, userType, path);
                return forbidden(exchange, "登录状态异常，请重新登录");
            }
            for (String pattern : rbacProperties.getMemberAllowedUrls()) {
                if (pathMatcher.match(pattern, path)) {
                    return chain.filter(exchange);
                }
            }
            // 能走到这里：该 path 不在 adminOnlyUrls（否则上面已拒绝），
            // 也不在 memberAllowedUrls —— 当前配置下属于“未归类接口”
            log.warn("[rbac] 拒绝（非管理员访问未归类接口）user={} type={} path={}",
                    username, userType, path);
            return forbidden(exchange, "该接口未对当前用户开放");
        }

        try {
            // ④ ★ fail-safe 前置检查：先确认「资源表发布端工作正常」。
            // 为什么必须单独判：Redis 的 entries() 对**不存在的 key** 返回空 Map 而不报错，
            // 于是无法区分「发布过，但确实没有资源需要校验」（合法，应放行）
            // 与「发布端从未成功发布」（故障，不能放行）—— 现在这两者都会走到
            // 「needed 为空 → 放行」，等于鉴权在数据缺失时反而更宽松（fail-open）。
            // 所以改判「发布标记」：缺标记 = 发布端故障 → 拒绝 + 告警。
            // ⚠️ 只防「从未发布」；「发布过但数据陈旧」不在本检查范围内（见实施日志待办 43）。
            if (!Boolean.TRUE.equals(stringRedisTemplate.hasKey(RbacCacheKeys.RESOURCE_MAP_PUBLISHED))) {
                log.error("[rbac] 资源表尚未发布（标记 {} 不存在）——mall-order 的 RbacDataPublisher "
                        + "可能预热失败，拒绝访问 path={}", RbacCacheKeys.RESOURCE_MAP_PUBLISHED, path);
                return forbidden(exchange, "鉴权数据未就绪，请稍后重试");
            }

            // ⑤ 全局资源表：找出访问该 path 需要哪些权限
            Map<Object, Object> resourceMap = stringRedisTemplate.opsForHash().entries(RbacCacheKeys.RESOURCE_MAP);
            Set<String> needed = new HashSet<>();
            for (Map.Entry<Object, Object> entry : resourceMap.entrySet()) {
                if (pathMatcher.match((String) entry.getKey(), path)) {
                    needed.add((String) entry.getValue());
                }
            }
            // ★ 未配置资源 → 放行（单体 DynamicAccessDecisionManager 的同款语义）
            if (needed.isEmpty()) {
                return chain.filter(exchange);
            }

            // ⑥ 该用户（管理员）拥有的权限，与 needed 求交集
            Set<String> owned = stringRedisTemplate.opsForSet()
                    .members(RbacCacheKeys.userPermKey(username));
            if (owned != null) {
                for (String perm : needed) {
                    if (owned.contains(perm)) {
                        return chain.filter(exchange);
                    }
                }
            }
            log.warn("[rbac] 拒绝（无权限）user={} path={} needed={}", username, path, needed);
            return forbidden(exchange, "抱歉，您没有访问权限");
        } catch (Exception e) {
            // Redis 不可用等异常：⚠️ 这里选择「拒绝」而非「放行」——
            // 鉴权系统故障时放行会造成越权，拒绝只影响可用性。
            log.error("[rbac] 鉴权数据读取失败，拒绝访问 path={}", path, e);
            return forbidden(exchange, "鉴权服务暂时不可用，请稍后重试");
        }
    }

    /** 统一返回 403，响应体与业务接口同构 */
    private Mono<Void> forbidden(ServerWebExchange exchange, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.FORBIDDEN);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        byte[] body;
        try {
            body = objectMapper.writeValueAsBytes(CommonResult.failed(ResultCode.FORBIDDEN, message));
        } catch (JsonProcessingException e) {
            body = "{\"code\":403,\"message\":\"forbidden\"}".getBytes(StandardCharsets.UTF_8);
        }
        DataBuffer buffer = response.bufferFactory().wrap(body);
        return response.writeWith(Mono.just(buffer));
    }

    /**
     * 排在 {@link AuthGlobalFilter}（-100）之后 —— 必须先验签拿到身份，才谈得上鉴权。
     * 又要在路由转发（正值）之前，所以取 -90。
     */
    @Override
    public int getOrder() {
        return -90;
    }
}
