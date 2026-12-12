package com.macro.mall.infrastructure.web.interceptor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.common.api.CommonResult;
import com.macro.mall.common.api.ResultCode;
import com.macro.mall.common.util.UserContext;
import com.macro.mall.common.web.annotation.RepeatSubmit;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * 后台写操作防重复提交拦截器。
 *
 * <p>前端必须为带 {@link RepeatSubmit} 的接口生成并传入
 * {@code X-Idempotency-Key}：同一次业务提交重试时复用同一个 key，
 * 新的业务操作必须生成新的 key。
 *
 * <p>三个钩子的职责：
 * <ul>
 *   <li>{@link #preHandle}：校验 key、抢 Redis 锁，重复直接 409；</li>
 *   <li>{@link #postHandle}：Controller 正常返回后标记成功；</li>
 *   <li>{@link #afterCompletion}：失败/异常/4xx/5xx 释放 key，成功保留 TTL。</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class RepeatSubmitInterceptor implements HandlerInterceptor {

    private static final Logger LOGGER = LoggerFactory.getLogger(RepeatSubmitInterceptor.class);

    private static final String KEY_ATTR = RepeatSubmitInterceptor.class.getName() + ".KEY";
    private static final String SUCCESS_ATTR = RepeatSubmitInterceptor.class.getName() + ".SUCCESS";
    private static final String IDEMPOTENCY_HEADER = "X-Idempotency-Key";
    private static final String KEY_PREFIX = "repeat:submit:";
    private static final int MAX_KEY_LENGTH = 128;

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }
        RepeatSubmit annotation = handlerMethod.getMethodAnnotation(RepeatSubmit.class);
        if (annotation == null) {
            return true;
        }

        String idempotencyKey = request.getHeader(IDEMPOTENCY_HEADER);
        if (!StringUtils.hasText(idempotencyKey)) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST,
                    ResultCode.BAD_REQUEST, "缺少 X-Idempotency-Key");
            return false;
        }
        if (idempotencyKey.length() > MAX_KEY_LENGTH) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST,
                    ResultCode.BAD_REQUEST, "X-Idempotency-Key 过长");
            return false;
        }

        String key = buildKey(request, idempotencyKey);
        Boolean first;
        try {
            first = stringRedisTemplate.opsForValue()
                    .setIfAbsent(key, "1", Duration.ofSeconds(annotation.interval()));
        } catch (DataAccessException ex) {
            // Redis 不可用时优先保证业务可用，和 RedisCacheAspect 的降级策略一致
            LOGGER.warn("防重复提交校验失败，本次放行: {}", key, ex);
            return true;
        }

        if (!Boolean.TRUE.equals(first)) {
            writeError(response, HttpServletResponse.SC_CONFLICT,
                    ResultCode.REPEAT_SUBMIT, annotation.message());
            return false;
        }

        request.setAttribute(KEY_ATTR, key);
        request.setAttribute(SUCCESS_ATTR, Boolean.FALSE);
        return true;
    }

    @Override
    public void postHandle(HttpServletRequest request, HttpServletResponse response, Object handler,
            ModelAndView modelAndView) {
        // Controller 正常返回；异常时不会进入这里
        request.setAttribute(SUCCESS_ATTR, Boolean.TRUE);
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
            Object handler, Exception ex) {
        String key = (String) request.getAttribute(KEY_ATTR);
        boolean success = Boolean.TRUE.equals(request.getAttribute(SUCCESS_ATTR));
        try {
            // 失败请求释放 key，允许用户立即重试；成功请求保留 TTL 防重
            if (key != null && (!success || ex != null || response.getStatus() >= 400)) {
                stringRedisTemplate.delete(key);
            }
        } catch (DataAccessException redisError) {
            LOGGER.warn("释放防重复提交 key 失败: {}", key, redisError);
        } finally {
            request.removeAttribute(KEY_ATTR);
            request.removeAttribute(SUCCESS_ATTR);
        }
    }

    private String buildKey(HttpServletRequest request, String idempotencyKey) {
        String user = UserContext.getUserName();
        String userKey = StringUtils.hasText(user) ? user : "anonymous";
        return KEY_PREFIX + userKey + ":" + request.getMethod() + ":"
                + request.getRequestURI() + ":key:" + idempotencyKey;
    }

    private void writeError(HttpServletResponse response, int httpStatus,
            ResultCode resultCode, String message) throws IOException {
        response.setStatus(httpStatus);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getWriter(), CommonResult.failed(resultCode, message));
    }
}
