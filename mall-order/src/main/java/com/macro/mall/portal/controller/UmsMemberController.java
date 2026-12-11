package com.macro.mall.portal.controller;

import com.macro.mall.common.api.CommonResult;
import com.macro.mall.common.util.UserContext;
import com.macro.mall.model.UmsMember;
import com.macro.mall.portal.service.UmsMemberService;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

import jakarta.servlet.http.HttpServletRequest;
import java.util.HashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/**
 * 会员管理Controller
 * Created by macro on 2018/8/3.
 */
@RestController
@Tag(name = "UmsMemberController", description = "会员登录注册管理")
@RequestMapping("/sso")
public class UmsMemberController {
    @Value("${jwt.tokenHeader}")
    private String tokenHeader;
    @Value("${jwt.tokenHead}")
    private String tokenHead;
    @Autowired
    private UmsMemberService memberService;

    @Operation(summary = "会员注册")
    @PostMapping("/register")
    public CommonResult register(@RequestParam String username,
            @RequestParam String password,
            @RequestParam String telephone,
            @RequestParam String authCode) {
        memberService.register(username, password, telephone, authCode);
        return CommonResult.success(null, "注册成功");
    }

    @Operation(summary = "会员登录")
    @PostMapping("/login")
    public CommonResult login(@RequestParam String username,
            @RequestParam String password) {
        String token = memberService.login(username, password);
        if (token == null) {
            return CommonResult.validateFailed("用户名或密码错误");
        }
        Map<String, String> tokenMap = new HashMap<>();
        tokenMap.put("token", token);
        tokenMap.put("tokenHead", tokenHead);
        return CommonResult.success(tokenMap);
    }

    @Operation(summary = "获取会员信息")
    @GetMapping("/info")
    public CommonResult info() {
        // ★ 微服务版：不用 Principal，改读网关注入的 X-User-Name（未登录时 getCurrentMember 内部会
        // Asserts.fail）
        if (UserContext.getUserName() == null) {
            return CommonResult.unauthorized(null);
        }
        UmsMember member = memberService.getCurrentMember();
        // ★ 空值保护：/sso/** 对「后台管理员 token」也是放行的，此时 username 是管理员而非会员，
        //   getByUsername 查不到 → 返回 null。若不做保护，下面的 copyProperties 会抛
        //   IllegalArgumentException（500）。这里降级成 401。
        if (member == null) {
            return CommonResult.unauthorized(null);
        }
        // ★ 脱敏：不能直接 member.setPassword(null) —— getCurrentMember() 返回的是 Redis 缓存里的
        //   同一个对象，改它会把缓存中的密码一起抹掉，之后登录的 BCrypt 校验必然失败。
        //   所以复制一份再置空（顺带避免 password 哈希外泄给前端）。
        UmsMember safeMember = new UmsMember();
        BeanUtils.copyProperties(member, safeMember);
        safeMember.setPassword(null);
        return CommonResult.success(safeMember);
    }

    @Operation(summary = "获取验证码")
    @GetMapping("/getAuthCode")
    public CommonResult getAuthCode(@RequestParam String telephone) {
        String authCode = memberService.generateAuthCode(telephone);
        return CommonResult.success(authCode, "获取验证码成功");
    }

    @Operation(summary = "会员修改密码")
    @PostMapping("/updatePassword")
    public CommonResult updatePassword(@RequestParam String telephone,
            @RequestParam String password,
            @RequestParam String authCode) {
        memberService.updatePassword(telephone, password, authCode);
        return CommonResult.success(null, "密码修改成功");
    }

    @Operation(summary = "刷新token")
    @GetMapping("/refreshToken")
    public CommonResult refreshToken(HttpServletRequest request) {
        String token = request.getHeader(tokenHeader);
        String refreshToken = memberService.refreshToken(token);
        if (refreshToken == null) {
            return CommonResult.failed("token已经过期！");
        }
        Map<String, String> tokenMap = new HashMap<>();
        tokenMap.put("token", refreshToken);
        tokenMap.put("tokenHead", tokenHead);
        return CommonResult.success(tokenMap);
    }
}
