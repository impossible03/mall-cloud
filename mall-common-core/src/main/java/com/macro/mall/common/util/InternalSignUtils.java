package com.macro.mall.common.util;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * 内部接口 HMAC 签名工具。
 *
 * <p>签名内容：HTTP 方法 + 换行 + 请求路径 + 换行 + 时间戳。
 * 服务端还会校验时间戳窗口，防止旧签名长期有效。
 */
public final class InternalSignUtils {

    public static final String TIMESTAMP_HEADER = "X-Internal-Timestamp";
    public static final String SIGNATURE_HEADER = "X-Internal-Signature";

    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private InternalSignUtils() {
    }

    public static String sign(String secret, String method, String path, String timestamp) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            String payload = method + "\n" + path + "\n" + timestamp;
            byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("内部接口签名失败", ex);
        }
    }

    public static boolean verify(String secret, String method, String path, String timestamp,
            String signature) {
        if (secret == null || signature == null || timestamp == null) {
            return false;
        }
        String expected = sign(secret, method, path, timestamp);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signature.getBytes(StandardCharsets.UTF_8));
    }
}
