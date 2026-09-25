package com.macro.mall.common.service;

import lombok.extern.slf4j.Slf4j;

import java.util.function.Consumer;
import java.util.function.Supplier;


@Slf4j
public class CacheTemplate {

    /**
     * 通用缓存模板：查缓存 -> 查库 -> 写缓存
     */
    public static <T> T get(String cacheKey,
                            Supplier<T> cacheGetter,
                            Supplier<T> dbLoader,
                            Consumer<T> cacheSetter) {
        // 1. 从缓存拿
        T data = cacheGetter.get();
        if (data != null) {
            log.debug("[缓存命中] key:{}", cacheKey);
            return data;
        }

        // 2. 缓存没有，从数据库拿
        log.debug("[缓存未命中] key:{}", cacheKey);
        data = dbLoader.get();

        // 3. 写回缓存
        if (data != null) {
            cacheSetter.accept(data);
        }

        return data;
    }
}
