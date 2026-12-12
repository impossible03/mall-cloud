package com.macro.mall.common.log;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 操作审计日志注解。
 *
 * <p>只有显式标注在 Controller 方法上的操作才进入操作日志，
 * 避免把查询、探针等全部接口都写一遍。
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface OperationLog {

    /**
     * 操作描述，例如“删除品牌”。
     */
    String value();
}
