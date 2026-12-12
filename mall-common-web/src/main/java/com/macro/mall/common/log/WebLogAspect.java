package com.macro.mall.common.log;

import cn.hutool.core.util.StrUtil;
import cn.hutool.core.util.URLUtil;
import cn.hutool.json.JSONUtil;
import com.macro.mall.common.constant.RequestIdConstants;
import com.macro.mall.common.domain.WebLog;
import com.macro.mall.common.util.RequestUtil;
import io.swagger.v3.oas.annotations.Operation;
import net.logstash.logback.marker.Markers;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.Signature;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 操作审计日志切面。
 *
 * <p>普通 HTTP 访问日志由 {@code RequestTraceFilter} 负责；本切面只处理
 * 显式标注 {@link OperationLog} 的 Controller 方法，避免全量 Controller 日志。
 */
@Aspect
@Component
@Order(1)
public class WebLogAspect {
    private static final Logger LOGGER = LoggerFactory.getLogger(WebLogAspect.class);

    private static final Pattern SENSITIVE_FIELD = Pattern.compile(
            "(\"(?:password|oldPassword|newPassword|token|authorization|accessToken|refreshToken)\"\\s*:\\s*\")[^\"]*(\")",
            Pattern.CASE_INSENSITIVE);

    @Around("@annotation(operationLog)")
    public Object doAround(ProceedingJoinPoint joinPoint, OperationLog operationLog) throws Throwable {
        long startTime = System.currentTimeMillis();
        Object result = null;
        Throwable error = null;
        try {
            result = joinPoint.proceed();
            return result;
        } catch (Throwable ex) {
            error = ex;
            throw ex;
        } finally {
            // 日志记录失败不能覆盖业务异常
            try {
                writeLog(joinPoint, operationLog, startTime,
                        System.currentTimeMillis(), result, error);
            } catch (Exception logError) {
                LOGGER.warn("记录操作日志失败", logError);
            }
        }
    }

    private void writeLog(ProceedingJoinPoint joinPoint, OperationLog operationLog,
            long startTime, long endTime, Object result, Throwable error) {
        WebLog webLog = new WebLog();
        webLog.setStartTime(startTime);
        webLog.setSpendTime((int) (endTime - startTime));
        webLog.setDescription(operationLog.value());

        ServletRequestAttributes attributes =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        HttpServletRequest request = attributes == null ? null : attributes.getRequest();
        if (request != null) {
            String urlStr = request.getRequestURL().toString();
            webLog.setBasePath(StrUtil.removeSuffix(urlStr, URLUtil.url(urlStr).getPath()));
            String username = request.getHeader("X-User-Name");
            webLog.setUsername(StrUtil.isBlank(username) ? request.getRemoteUser() : username);
            webLog.setIp(RequestUtil.getRequestIp(request));
            webLog.setMethod(request.getMethod());
            webLog.setUri(request.getRequestURI());
            webLog.setUrl(request.getRequestURL().toString());
        }

        Signature signature = joinPoint.getSignature();
        MethodSignature methodSignature = (MethodSignature) signature;
        Method method = methodSignature.getMethod();
        if (StrUtil.isBlank(webLog.getDescription()) && method.isAnnotationPresent(Operation.class)) {
            webLog.setDescription(method.getAnnotation(Operation.class).summary());
        }
        webLog.setParameter(safeParameter(getParameter(method, joinPoint.getArgs())));

        if (error != null) {
            webLog.setException(error.getClass().getSimpleName()
                    + (error.getMessage() == null ? "" : ": " + error.getMessage()));
        } else {
            webLog.setResult(summarizeResult(result));
        }

        Map<String, Object> logMap = new HashMap<>();
        logMap.put("url", webLog.getUrl());
        logMap.put("method", webLog.getMethod());
        logMap.put("username", webLog.getUsername());
        logMap.put("requestId", MDC.get(RequestIdConstants.MDC_KEY));
        logMap.put("parameter", webLog.getParameter());
        logMap.put("spendTime", webLog.getSpendTime());
        logMap.put("description", webLog.getDescription());
        if (webLog.getException() != null) {
            logMap.put("exception", webLog.getException());
        }

        String logJson = JSONUtil.parse(webLog).toString();
        if (error != null) {
            LOGGER.error(Markers.appendEntries(logMap), logJson, error);
        } else {
            LOGGER.info(Markers.appendEntries(logMap), logJson);
        }
    }

    /**
     * 参数整体 JSON 化后脱敏，避免密码、token 原样落日志。
     */
    private Object safeParameter(Object parameter) {
        if (parameter == null) {
            return null;
        }
        return sanitize(JSONUtil.toJsonStr(parameter));
    }

    private String sanitize(String json) {
        if (json == null) {
            return null;
        }
        return SENSITIVE_FIELD.matcher(json).replaceAll("$1******$2");
    }

    /**
     * 结果只记录摘要，避免列表/大对象把日志撑爆。
     */
    private Object summarizeResult(Object result) {
        if (result == null) {
            return null;
        }
        if (result instanceof Collection<?> collection) {
            return "Collection(size=" + collection.size() + ")";
        }
        if (result instanceof Map<?, ?> map) {
            return "Map(size=" + map.size() + ")";
        }
        if (result.getClass().isArray()) {
            return "Array(length=" + Array.getLength(result) + ")";
        }
        return result.getClass().getSimpleName();
    }

    /**
     * 根据方法和传入的参数获取请求参数
     */
    private Object getParameter(Method method, Object[] args) {
        List<Object> argList = new ArrayList<>();
        Parameter[] parameters = method.getParameters();
        for (int i = 0; i < parameters.length; i++) {
            // 将RequestBody注解修饰的参数作为请求参数
            RequestBody requestBody = parameters[i].getAnnotation(RequestBody.class);
            if (requestBody != null) {
                argList.add(args[i]);
            }
            // 将RequestParam注解修饰的参数作为请求参数
            RequestParam requestParam = parameters[i].getAnnotation(RequestParam.class);
            if (requestParam != null) {
                Map<String, Object> map = new HashMap<>();
                String key = parameters[i].getName();
                if (!StrUtil.isEmpty(requestParam.value())) {
                    key = requestParam.value();
                }
                if (args[i] != null) {
                    map.put(key, args[i]);
                    argList.add(map);
                }
            }
        }
        if (argList.size() == 0) {
            return null;
        } else if (argList.size() == 1) {
            return argList.get(0);
        } else {
            return argList;
        }
    }
}
