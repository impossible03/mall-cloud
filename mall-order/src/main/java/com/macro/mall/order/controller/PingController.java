package com.macro.mall.order.controller;

import com.macro.mall.common.api.CommonResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * 连通性探针 —— 第 2 步专门用来验证两件事：
 * <ol>
 *   <li>「网关 → mall-order」的路由是否打通</li>
 *   <li>网关的 {@code AuthGlobalFilter} 是否把用户信息头透传下来了</li>
 * </ol>
 *
 * <p>{@code /order/**} **不在**网关白名单里 —— 所以这个接口访问时必须带 token，
 * 正好用来验证「未登录返回 401」这条路径。
 */
@RestController
public class PingController {

    @GetMapping("/order/ping")
    public CommonResult<String> ping(
            @RequestHeader(value = "X-User-Name", required = false) String userName) {
        // userName 有值 = 网关验签通过并注入了用户信息（见 AuthGlobalFilter）
        return CommonResult.success("mall-order ok，user=" + userName);
    }
}