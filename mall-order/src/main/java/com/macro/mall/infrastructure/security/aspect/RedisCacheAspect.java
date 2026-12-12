package com.macro.mall.infrastructure.security.aspect;

import com.macro.mall.infrastructure.security.annotation.CacheException;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.Signature;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;

/**
 * Redis缓存切面，防止Redis宕机影响正常业务逻辑。
 *
 * <p>降级语义：
 * <ul>
 *   <li>未标注 {@link CacheException} 的方法：Redis 异常只记日志，返回 null，调用方需按 null 处理；</li>
 *   <li>标注 {@link CacheException} 的方法：Redis 异常继续抛出，不允许静默降级。</li>
 * </ul>
 */
@Aspect
@Component
@Order(2)
public class RedisCacheAspect {
    private static final Logger LOGGER = LoggerFactory.getLogger(RedisCacheAspect.class);

    @Pointcut("execution(public * com.macro.mall..service..*CacheService.*(..))"
            + " || execution(public * com.macro.mall..service..*CacheServiceImpl.*(..))")
    public void cacheAspect() {
    }

    @Around("cacheAspect()")
    public Object doAround(ProceedingJoinPoint joinPoint) throws Throwable {
        Signature signature = joinPoint.getSignature();
        MethodSignature methodSignature = (MethodSignature) signature;
        Method method = methodSignature.getMethod();
        Method targetMethod = joinPoint.getTarget() == null
                ? method
                : AopUtils.getMostSpecificMethod(method, joinPoint.getTarget().getClass());
        try {
            return joinPoint.proceed();
        } catch (DataAccessException ex) {
            // 接口方法和实现方法上的 @CacheException 都要识别
            if (targetMethod.isAnnotationPresent(CacheException.class)
                    || method.isAnnotationPresent(CacheException.class)) {
                throw ex;
            }
            LOGGER.error("Redis 缓存操作失败，已降级返回 null: {}", targetMethod.toGenericString(), ex);
            return null;
        }
    }

}
