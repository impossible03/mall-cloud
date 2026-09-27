package com.macro.mall.gateway.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 前后台隔离配置：① 后台专属路径（黑名单）② 前台允许清单（白名单）。
 *
 * <p>
 * ★ 为什么需要它：单体时代 <code>mall-admin</code> 与 <code>mall-portal</code>
 * 用**两套不同密钥**，前台会员的 token 拿去打后台接口会**验签失败**，天然隔离。
 * 合并成 mall-order 后两边共用一套密钥 → 会员 token 也能过网关验签，
 * 所以必须靠 token 里的 <code>userType</code> 显式判断（见 {@code JwtUtil.generateToken}）。
 *
 * <p>
 * ⚠️ 这是对 RBAC 的**补充**而非替代：RBAC 是"未配置资源即放行"（与单体一致），
 * 那些没被 <code>ums_resource</code> 覆盖到的后台接口就得靠本配置兜住。
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "secure.rbac")
public class RbacProperties {

    /** 前台会员（非 admin）访问这些路径 → 403。用于"一眼就知道是后台的"路径族 */
    private List<String> adminOnlyUrls = new ArrayList<>();

    /**
     * ★ 前台会员**可**访问的路径（Ant 风格，正向允许清单）—— 不在清单里的一律 403。
     *
     * <p>
     * 为什么用正向清单而不是"登记后台接口"的负面清单：
     * <ul>
     * <li>负面清单**漏一项就漏一个洞**，将来新增后台接口时很容易忘记登记；</li>
     * <li>正向清单让新增后台接口**自动受保护**（默认拒绝），安全默认值更合理。</li>
     * </ul>
     * 代价：漏登记一个前台接口会挡住正常的会员调用 —— 所以清单来源必须是
     * 「portal 包下所有 Controller 的 @RequestMapping 实扫结果」，不能凭印象写。
     */
    private List<String> memberAllowedUrls = new ArrayList<>();
}