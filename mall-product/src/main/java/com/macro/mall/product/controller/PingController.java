package com.macro.mall.product.controller;

import com.macro.mall.common.api.CommonResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 连通性探针 —— 第 2 步专门用来验证「网关 → mall-product」的路由是否打通。
 *
 * <p>路径故意挂在 {@code /product/**} 下：网关用 R1 方案按一级路径匹配，
 * 裸路径 {@code /ping} 是**不会被路由**的（会由网关直接返回 404）。
 *
 * <p>{@code /product/**} 在网关白名单里（前台免登录浏览），所以这个接口无需 token。
 */
@RestController
public class PingController {

    @GetMapping("/product/ping")
    public CommonResult<String> ping() {
        return CommonResult.success("mall-product ok");
    }
}