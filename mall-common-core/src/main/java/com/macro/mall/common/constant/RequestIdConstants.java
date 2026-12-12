package com.macro.mall.common.constant;

/**
 * 请求链路标识常量。
 *
 * <p>网关生成/透传，业务服务的 Servlet Filter 读取并写入 MDC，
 * 从而让 gateway → product/order/ai 的日志可以用同一个 requestId 串起来。
 */
public final class RequestIdConstants {

    /**
     * HTTP 请求/响应头名称。
     */
    public static final String HEADER = "X-Request-Id";

    /**
     * Logback MDC key。
     */
    public static final String MDC_KEY = "requestId";

    private RequestIdConstants() {
    }
}
