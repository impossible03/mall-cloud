package com.macro.mall.ai.controller;

import com.macro.mall.common.api.CommonResult;
import com.macro.mall.common.util.UserContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 服务连通性探针，用来在接模型之前验证网关链路：
 *
 * <ol>
 *   <li>{@code /ai/chat/ping} 在网关的会员白名单 {@code /ai/chat/**} 内，
 *       会员 token 和后台 token 都应能访问；</li>
 *   <li>{@code /ai/admin/ping} 在 {@code admin-only-urls} 内，
 *       会员 token 应返回 403，后台 token 才可通过；</li>
 *   <li>返回值里的 user 来自网关注入的 {@code X-User-Name}，
 *       能验证 {@code UserContext} 是否拿到当前用户。</li>
 * </ol>
 */
@RestController
@RequestMapping("/ai")
public class AiPingController {

    @GetMapping("/chat/ping")
    public CommonResult<String> chatPing() {
        return CommonResult.success("mall-ai chat ok, user=" + UserContext.getUserName());
    }

    @GetMapping("/admin/ping")
    public CommonResult<String> adminPing() {
        return CommonResult.success("mall-ai admin ok, user=" + UserContext.getUserName());
    }
}
