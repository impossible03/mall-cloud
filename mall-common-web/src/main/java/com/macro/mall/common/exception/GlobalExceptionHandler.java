package com.macro.mall.common.exception;

import cn.hutool.core.util.StrUtil;
import com.macro.mall.common.api.CommonResult;
import com.macro.mall.common.api.IErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.sql.SQLSyntaxErrorException;

/**
 * 全局异常处理类
 * Created by macro on 2020/2/27.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(value = ApiException.class)
    public CommonResult handle(ApiException e) {
        if (e.getErrorCode() != null) {
            return CommonResult.failed(e.getErrorCode());
        }
        return CommonResult.failed(e.getMessage());
    }

    @ExceptionHandler(value = { MethodArgumentNotValidException.class, BindException.class })
    public CommonResult handleValidException(Exception e) {

        BindingResult bindingResult = null;

        // 统一获取 BindingResult
        if (e instanceof MethodArgumentNotValidException) {
            bindingResult = ((MethodArgumentNotValidException) e).getBindingResult();
        } else if (e instanceof BindException) {
            bindingResult = ((BindException) e).getBindingResult();
        }

        String message = null;
        if (bindingResult != null && bindingResult.hasErrors()) {
            FieldError fieldError = bindingResult.getFieldError();
            if (fieldError != null) {
                message = fieldError.getField() + fieldError.getDefaultMessage();
            }
        }

        return CommonResult.validateFailed(message);
    }

    @ExceptionHandler(value = SQLSyntaxErrorException.class)
    public CommonResult handleSQLSyntaxErrorException(SQLSyntaxErrorException e) {
        String message = e.getMessage();
        if (StrUtil.isNotEmpty(message) && message.contains("denied")) {
            message = "演示环境暂无修改权限，如需修改数据可本地搭建后台服务！";
        }
        return CommonResult.failed(message);
    }

    /**
     * ★ 兜底 handler：任何没有被上面几个专用 handler 覆盖的异常都落到这里。
     *
     * <h4>为什么必须加</h4>
     * 之前只有 ApiException / 参数校验 / SQLSyntaxErrorException 三个 handler，
     * 其它任何异常都会漏到 Spring Boot 的默认错误页：
     * 
     * <pre>{@code {"timestamp":"...","status":500,"error":"Internal Server Error","path":"/xxx"}}</pre>
     * 
     * —— 响应体里**看不到任何原因**，排查只能翻日志。实测代价很大：定位一个
     * <code>ClassNotFoundException</code> 绕了一大圈（见实施日志·教训二十九）。
     *
     * <h4>为什么先判断 {@link ErrorResponse}</h4>
     * Spring 6 起，框架自身的「语义异常」都实现了 {@link ErrorResponse}：
     * 404（NoHandlerFoundException）、405（HttpRequestMethodNotSupportedException）、
     * 415（HttpMediaTypeNotSupportedException）、参数类型不匹配等。
     * <b>这类异常不能一律当 500 处理</b> —— 否则「路径写错」会被包装成 code=500，
     * 把路由问题伪装成服务故障。这里保留它们的原始状态码。
     *
     * <h4>响应里是否暴露异常细节</h4>
     * 本工程定位是学习 / 演示，<b>暴露</b>（异常类型 + message）能显著提升排查效率；
     * 生产环境应改为固定文案，只把细节写进日志。
     */
    @ExceptionHandler(value = Exception.class)
    public ResponseEntity<CommonResult> handleUncaughtException(Exception e) {
        LOGGER.error("[global-exception] 未预期异常: {}", e.getMessage(), e);
        if (e instanceof ErrorResponse errorResponse) {
            // 框架语义异常（404 / 405 / 415 / 参数类型不匹配…）：保留原始 HTTP 状态码，
            // 并让响应体的 code 与之**保持一致** —— 否则会出现「HTTP 404 但 body.code=500」
            // 这种自相矛盾，前端按 code 判断会把「路径写错」误判成「服务故障」。
            HttpStatusCode statusCode = errorResponse.getStatusCode();
            String detail = errorResponse.getBody().getDetail();
            String message = (detail != null && !detail.isEmpty()) ? detail : e.getMessage();
            IErrorCode statusAsCode = new IErrorCode() {
                @Override
                public long getCode() {
                    return statusCode.value();
                }

                @Override
                public String getMessage() {
                    return message;
                }
            };
            return ResponseEntity.status(statusCode).body(CommonResult.failed(statusAsCode, message));
        }
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(CommonResult.failed("系统内部错误：" + e.getClass().getSimpleName() + " -> " + e.getMessage()));
    }
}
