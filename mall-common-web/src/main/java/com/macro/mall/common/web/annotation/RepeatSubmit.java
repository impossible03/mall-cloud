package com.macro.mall.common.web.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 防重复提交注解。
 *
 * <p>用于后台写操作；拦截器会以“用户 + 方法 + URI + 请求参数摘要”为 key，
 * 在 Redis 中通过 setIfAbsent 抢占，重复请求直接返回 409。
 *
 * <p>请求体是 JSON 的接口，拦截器在 preHandle 阶段拿不到 body，
 * 建议前端额外传 {@code X-Idempotency-Key} 请求头；不传时退化为
 * “用户 + 方法 + URI + query 参数”维度。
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
