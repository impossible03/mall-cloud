package com.macro.mall.common.web.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.common.api.CommonResult;
import com.macro.mall.common.api.ResultCode;
import com.macro.mall.common.util.InternalSignUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 内部接口签名校验 Filter。
 *
 * <p>只拦截 {@code /internal/**}，校验：
 * <ul>
 *   <li>{@code X-Internal-Timestamp} 是否在允许时间窗内；</li>
 *   <li>{@code X-Internal-Signature} 是否为合法 HMAC-SHA256。</li>
 * </ul>
 *
 * <p>通过 {@code internal.sign.enabled=true} 开启；默认关闭，避免本地未配置密钥时阻断内部调用。
 */
@Component
@ConditionalOnProperty(prefix = "internal.sign", name = "enabled", havingValue = "true")
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class InternalApiFilter extends OncePerRequestFilter {

    private static final Logger LOGGER = LoggerFactory.getLogger(InternalApiFilter.class);

    private final String secret;
    private final long allowedSkewMs;
    private final ObjectMapper objectMapper;

    public InternalApiFilter(
            @Value("${internal.sign.secret:}") String secret,
            @Value("${internal.sign.allowed-skew-ms:300000}") long allowedSkewMs,
            ObjectMapper objectMapper) {
        this.secret = secret;
        this.allowedSkewMs = allowedSkewMs;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/internal/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if (!StringUtils.hasText(secret)) {
            LOGGER.error("internal.sign.enabled=true 但 internal.sign.secret 为空");
            writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    ResultCode.FAILED, "内部接口签名未配置");
            return;
        }

        String timestamp = request.getHeader(InternalSignUtils.TIMESTAMP_HEADER);
        String signature = request.getHeader(InternalSignUtils.SIGNATURE_HEADER);
        if (!StringUtils.hasText(timestamp) || !StringUtils.hasText(signature)) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED,
                    ResultCode.UNAUTHORIZED, "缺少内部接口签名");
            return;
        }

        long timestampValue;
        try {
            timestampValue = Long.parseLong(timestamp);
        } catch (NumberFormatException ex) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED,
                    ResultCode.UNAUTHORIZED, "内部接口时间戳非法");
            return;
        }
        long now = System.currentTimeMillis();
        if (timestampValue < now - allowedSkewMs || timestampValue > now + allowedSkewMs) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED,
                    ResultCode.UNAUTHORIZED, "内部接口签名已过期");
            return;
        }

        boolean valid = InternalSignUtils.verify(secret, request.getMethod(),
                request.getRequestURI(), timestamp, signature);
        if (!valid) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED,
                    ResultCode.UNAUTHORIZED, "内部接口签名校验失败");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private void writeError(HttpServletResponse response, int httpStatus,
            ResultCode resultCode, String message) throws IOException {
        response.setStatus(httpStatus);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getWriter(), CommonResult.failed(resultCode, message));
    }
}
