package com.macro.mall.common.web.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.common.util.InternalSignUtils;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InternalApiFilterTest {

    private static final String SECRET = "test-secret";
    private static final String PATH = "/internal/sku/listByProductId";

    private final InternalApiFilter filter =
            new InternalApiFilter(SECRET, 300_000, new ObjectMapper());

    @Test
    void shouldRejectMissingSignature() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", PATH);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains("缺少内部接口签名"));
    }

    @Test
    void shouldRejectExpiredTimestamp() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", PATH);
        String timestamp = String.valueOf(System.currentTimeMillis() - 400_000);
        request.addHeader(InternalSignUtils.TIMESTAMP_HEADER, timestamp);
        request.addHeader(InternalSignUtils.SIGNATURE_HEADER,
                InternalSignUtils.sign(SECRET, "POST", PATH, timestamp));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains("已过期"));
    }

    @Test
    void shouldRejectWrongSignature() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", PATH);
        String timestamp = String.valueOf(System.currentTimeMillis());
        request.addHeader(InternalSignUtils.TIMESTAMP_HEADER, timestamp);
        request.addHeader(InternalSignUtils.SIGNATURE_HEADER, "wrong-signature");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains("校验失败"));
    }

    @Test
    void shouldPassValidSignature() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", PATH);
        String timestamp = String.valueOf(System.currentTimeMillis());
        request.addHeader(InternalSignUtils.TIMESTAMP_HEADER, timestamp);
        request.addHeader(InternalSignUtils.SIGNATURE_HEADER,
                InternalSignUtils.sign(SECRET, "POST", PATH, timestamp));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(200, response.getStatus());
    }

    @Test
    void shouldSkipNonInternalPath() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/product/list");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(200, response.getStatus());
        assertFalse(response.getContentAsString().contains("内部接口"));
    }
}
