package com.macro.mall.gateway.filter;

import com.macro.mall.common.constant.RequestIdConstants;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * 网关请求 ID Filter。
 *
 * <p>在 AuthGlobalFilter 之前生成/复用 X-Request-Id：
 * <ul>
 *   <li>客户端已带则原样透传；</li>
 *   <li>没有则生成，并写入下游请求头和响应头；</li>
 *   <li>下游 MVC 服务的 RequestTraceFilter 会读取同一个值写入 MDC。</li>
 * </ul>
 */
@Component
public class RequestIdGlobalFilter implements GlobalFilter, Ordered {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String requestId = exchange.getRequest().getHeaders().getFirst(RequestIdConstants.HEADER);
        if (!StringUtils.hasText(requestId)) {
            requestId = UUID.randomUUID().toString().replace("-", "");
        }

        ServerHttpRequest request = exchange.getRequest().mutate()
                .header(RequestIdConstants.HEADER, requestId)
                .build();
        exchange.getResponse().getHeaders().set(RequestIdConstants.HEADER, requestId);
        return chain.filter(exchange.mutate().request(request).build());
    }

    @Override
    public int getOrder() {
        // 必须早于 AuthGlobalFilter（-100），保证鉴权失败时也能带回 requestId
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
