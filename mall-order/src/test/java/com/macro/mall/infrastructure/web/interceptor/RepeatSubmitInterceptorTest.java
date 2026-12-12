package com.macro.mall.infrastructure.web.interceptor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.common.api.CommonResult;
import com.macro.mall.common.util.UserContext;
import com.macro.mall.common.web.annotation.RepeatSubmit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;

import java.lang.reflect.Method;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RepeatSubmitInterceptorTest {

    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOperations;
    private RepeatSubmitInterceptor interceptor;

    @BeforeEach
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        valueOperations = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        interceptor = new RepeatSubmitInterceptor(redisTemplate, new ObjectMapper());
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void shouldRejectMissingIdempotencyKey() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/order/delete");
        request.addHeader(UserContext.HEADER_USER_NAME, "admin");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(request, response, handlerMethod());

        assertFalse(allowed);
        assertEquals(400, response.getStatus());
        assertTrue(response.getContentAsString().contains("X-Idempotency-Key"));
        verify(redisTemplate, never()).opsForValue();
    }

    @Test
    void shouldRejectDuplicateSubmit() throws Exception {
        when(valueOperations.setIfAbsent(anyString(), eq("1"), any(Duration.class)))
                .thenReturn(false);
        MockHttpServletRequest request = request();
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(request, response, handlerMethod());

        assertFalse(allowed);
        assertEquals(409, response.getStatus());
        assertTrue(response.getContentAsString().contains("请勿重复提交"));
    }

    @Test
    void shouldKeepKeyAfterSuccess() throws Exception {
        when(valueOperations.setIfAbsent(anyString(), eq("1"), any(Duration.class)))
                .thenReturn(true);
        MockHttpServletRequest request = request();
        MockHttpServletResponse response = new MockHttpServletResponse();
        HandlerMethod handler = handlerMethod();

        assertTrue(interceptor.preHandle(request, response, handler));
        interceptor.postHandle(request, response, handler, null);
        interceptor.afterCompletion(request, response, handler, null);

        verify(redisTemplate, never()).delete(anyString());
    }

    @Test
    void shouldReleaseKeyAfterFailure() throws Exception {
        when(valueOperations.setIfAbsent(anyString(), eq("1"), any(Duration.class)))
                .thenReturn(true);
        MockHttpServletRequest request = request();
        MockHttpServletResponse response = new MockHttpServletResponse();
        HandlerMethod handler = handlerMethod();

        assertTrue(interceptor.preHandle(request, response, handler));
        interceptor.afterCompletion(request, response, handler, new RuntimeException("boom"));

        verify(redisTemplate).delete(anyString());
    }

    private MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/order/delete");
        request.addHeader(UserContext.HEADER_USER_NAME, "admin");
        request.addHeader("X-Idempotency-Key", "idem-123");
        return request;
    }

    private HandlerMethod handlerMethod() throws NoSuchMethodException {
        Method method = TestController.class.getMethod("submit", String.class);
        return new HandlerMethod(new TestController(), method);
    }

    static class TestController {

        @RepeatSubmit(interval = 3)
        public CommonResult<Void> submit(String id) {
            return CommonResult.success(null);
        }
    }
}
