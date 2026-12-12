package com.macro.mall.common.web.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 防重复提交注解。
 *
 * <p>用于后台写操作；前端必须为每次业务提交传 {@code X-Idempotency-Key}：
 * 同一次提交的重试复用同一个 key，新的业务操作生成新的 key。
 * 拦截器以“用户 + 方法 + URI + key”为 Redis key，通过 setIfAbsent 抢占，
 * 重复请求直接返回 409；缺少 key 返回 400。
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RepeatSubmit {

    /**
     * 防重时间窗，单位秒。
     */
    int interval() default 3;

    /**
     * 重复提交时的提示语。
     */
    String message() default "请勿重复提交";
}
