package com.macro.mall.common.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InternalSignUtilsTest {

    private static final String SECRET = "test-secret";
    private static final String PATH = "/internal/sku/listByProductId";
    private static final String TIMESTAMP = "1700000000000";

    @Test
    void shouldVerifyValidSignature() {
        String signature = InternalSignUtils.sign(SECRET, "POST", PATH, TIMESTAMP);
        assertTrue(InternalSignUtils.verify(SECRET, "POST", PATH, TIMESTAMP, signature));
    }

    @Test
    void shouldRejectTamperedRequest() {
        String signature = InternalSignUtils.sign(SECRET, "POST", PATH, TIMESTAMP);
        assertFalse(InternalSignUtils.verify(SECRET, "GET", PATH, TIMESTAMP, signature));
        assertFalse(InternalSignUtils.verify(SECRET, "POST", PATH + "/other", TIMESTAMP, signature));
        assertFalse(InternalSignUtils.verify("other-secret", "POST", PATH, TIMESTAMP, signature));
    }

    @Test
    void shouldRejectMissingSignature() {
        assertFalse(InternalSignUtils.verify(SECRET, "POST", PATH, TIMESTAMP, null));
    }
}
