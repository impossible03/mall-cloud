package com.macro.mall.infrastructure.feign;

import com.macro.mall.common.util.InternalSignUtils;
import feign.Request;
import feign.RequestTemplate;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InternalFeignInterceptorTest {

    private final InternalFeignInterceptor interceptor = new InternalFeignInterceptor("test-secret");

    @Test
    void shouldSignInternalRequest() {
        RequestTemplate template = new RequestTemplate()
                .method(Request.HttpMethod.POST)
                .uri("/internal/sku/listByProductId");

        interceptor.apply(template);

        assertNotNull(template.headers().get(InternalSignUtils.TIMESTAMP_HEADER));
        assertNotNull(template.headers().get(InternalSignUtils.SIGNATURE_HEADER));
    }

    @Test
    void shouldNotSignExternalRequest() {
        RequestTemplate template = new RequestTemplate()
                .method(Request.HttpMethod.GET)
                .uri("/product/list");

        interceptor.apply(template);

        assertFalse(template.headers().containsKey(InternalSignUtils.SIGNATURE_HEADER));
        assertTrue(template.headers().isEmpty());
    }
}
