package com.macro.mall.common.api;

import lombok.Getter;

/**
 * API返回码封装类
 * Created by macro on 2019/4/19.
 */
@Getter
public enum ResultCode implements IErrorCode {
    SUCCESS(200, "操作成功"),
    FAILED(500, "操作失败"),
    BAD_REQUEST(400, "请求参数错误"),
    REPEAT_SUBMIT(409, "请勿重复提交"),
    VALIDATE_FAILED(404, "参数检验失败"),
    UNAUTHORIZED(401, "暂未登录或token已经过期"),
    FORBIDDEN(403, "没有相关权限");
    private final long code;
    private final String message;

    ResultCode(long code, String message) {
        this.code = code;
        this.message = message;
    }

}
