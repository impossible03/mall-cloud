package com.macro.mall.infrastructure.feign;

import com.macro.mall.common.util.InternalSignUtils;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 给 mall-product 发往内部接口的 Feign 请求加签名。
 */
@Component
@ConditionalOnProperty(prefix = "internal.sign", name = "enabled", havingValue = "true")
public class InternalFeignInterceptor implements RequestInterceptor {

    private final String secret;

    public InternalFeignInterceptor(@Value("${internal.sign.secret:}") String secret) {
        this.secret = secret;
    }

    @Override
    public void apply(RequestTemplate template) {
        String path = template.path();
        int queryIndex = path.indexOf('?');
        if (queryIndex >= 0) {
            path = path.substring(0, queryIndex);
        }
        if (!path.startsWith("/internal/") || !StringUtils.hasText(secret)) {
            return;
        }
        String timestamp = String.valueOf(System.currentTimeMillis());
        String signature = InternalSignUtils.sign(secret, template.method(), path, timestamp);
        template.header(InternalSignUtils.TIMESTAMP_HEADER, timestamp);
        template.header(InternalSignUtils.SIGNATURE_HEADER, signature);
    }
}
