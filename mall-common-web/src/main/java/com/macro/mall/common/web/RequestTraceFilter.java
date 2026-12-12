package com.macro.mall.common.web;

import com.macro.mall.common.constant.RequestIdConstants;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * 请求链路追踪 Filter。
 *
 * <p>职责：
 * <ul>
 *   <li>优先复用网关透传的 {@code X-Request-Id}，没有则生成一个；</li>
 *   <li>写入响应头和 MDC，后续日志可通过 {@code %X{requestId}} 输出；</li>
 *   <li>在 finally 中记录整个 HTTP 请求的耗时和响应状态；</li>
 *   <li>finally 清理 MDC，避免线程池复用导致 requestId 串请求。</li>
 * </ul>
 *
 * <p>注意：这是 Servlet Filter，只适用于 product/order/ai/search 这类 Spring MVC 服务；
 * 网关是 WebFlux，使用单独的 GlobalFilter。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestTraceFilter extends OncePerRequestFilter {

    private static final Logger LOGGER = LoggerFactory.getLogger(RequestTraceFilter.class);

    /**
     * 正常请求只打 DEBUG；超过该耗时才打 WARN。
     */
    @Value("${web.trace.slow-threshold-ms:500}")
    private long slowThresholdMs = 500;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String requestId = request.getHeader(RequestIdConstants.HEADER);
        if (!StringUtils.hasText(requestId)) {
            requestId = UUID.randomUUID().toString().replace("-", "");
        }

        long startTime = System.currentTimeMillis();
        MDC.put(RequestIdConstants.MDC_KEY, requestId);
        response.setHeader(RequestIdConstants.HEADER, requestId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            long cost = System.currentTimeMillis() - startTime;
            int status = response.getStatus();
            if (status >= 500) {
                LOGGER.error("http error: method={} uri={} status={} cost={}ms requestId={}",
                        request.getMethod(), request.getRequestURI(), status, cost, requestId);
            } else if (status >= 400 || cost >= slowThresholdMs) {
                LOGGER.warn("http slow/error: method={} uri={} status={} cost={}ms requestId={}",
                        request.getMethod(), request.getRequestURI(), status, cost, requestId);
            } else if (LOGGER.isDebugEnabled()) {
                LOGGER.debug("http access: method={} uri={} status={} cost={}ms requestId={}",
                        request.getMethod(), request.getRequestURI(), status, cost, requestId);
            }
            MDC.remove(RequestIdConstants.MDC_KEY);
        }
    }
}
