package com.macro.mall.common.util;

import com.macro.mall.common.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * JWT 工具类 —— 网关验签 + 服务签发共用，**不依赖 Spring Security**（WebFlux 栈也能用）。
 *
 * <p>
 * ★ 与 mall-security 的 {@code JwtTokenUtil} 保持「token 格式完全一致」：
 * 
 * <pre>
 *   header    : {"alg":"HS512","typ":"JWT"}
 *   payload   : {"sub": 用户名, "created": 签发时间, "exp": 过期时间}
 *   signature : HMACSHA512(base64Url(header) + "." + base64Url(payload), secret)
 * </pre>
 * 
 * 所以单体（mall-admin / mall-portal）签发的 token，网关能直接验过 ——
 * 互通靠的是「**同格式 + 同密钥**」，不是代码共享。
 */
public class JwtUtil {

    private static final Logger LOGGER = LoggerFactory.getLogger(JwtUtil.class);
    private static final String CLAIM_KEY_USERNAME = "sub";
    private static final String CLAIM_KEY_CREATED = "created";
    /** ★ 用户类型声明 —— 用于区分「后台管理员」与「前台会员」（见 generateToken 的说明） */
    public static final String CLAIM_KEY_USER_TYPE = "userType";
    public static final String USER_TYPE_ADMIN = "admin";
    public static final String USER_TYPE_MEMBER = "member";

    /** 签发用第 0 个，验签逐个尝试 */
    private final List<SecretKey> secretKeys;
    /** 有效期（秒） */
    private final Long expiration;

    public JwtUtil(JwtProperties jwtProperties) {
        this(jwtProperties.getSecrets(), jwtProperties.getExpiration());
    }

    public JwtUtil(List<String> secrets, Long expiration) {
        if (secrets == null || secrets.isEmpty()) {
            throw new IllegalStateException("jwt.secrets 未配置：验签/签发需要至少一个密钥");
        }
        this.secretKeys = secrets.stream()
                .map(s -> Keys.hmacShaKeyFor(s.getBytes(StandardCharsets.UTF_8)))
                .toList();
        this.expiration = expiration;
    }

    /**
     * 校验并解析 token。
     * 签名不对 / 已过期 / 格式错 → 返回 {@code null}（不抛异常，调用方按「未通过」处理）。
     */
    public Claims parse(String token) {
        for (SecretKey key : secretKeys) {
            try {
                return Jwts.parser()
                        .verifyWith(key)
                        .build()
                        .parseSignedClaims(token)
                        .getPayload();
            } catch (Exception ignore) {
                // 换个密钥继续试（多密钥兼容的代价就是多几次解析）
            }
        }
        LOGGER.warn("JWT 校验失败（已尝试 {} 个密钥）", secretKeys.size());
        return null;
    }

    /** 从 token 中取用户名（即 sub 声明） */
    public String getUserNameFromToken(String token) {
        Claims claims = parse(token);
        return claims == null ? null : claims.getSubject();
    }

    /**
     * 签发 token（不带用户类型）。保留给不区分前后台的场景。
     */
    public String generateToken(String username) {
        return generateToken(username, null);
    }

    /**
     * 签发 token，并把「用户类型」写进 claims。
     *
     * <p>
     * ★ 为什么需要 userType：单体时代 admin 与 portal 用的是**两套不同密钥**，
     * 前台会员的 token 拿去打后台接口会**验签失败**，天然隔离。
     * 合并成一个 mall-order 后两边共用一套密钥 → 会员 token 也能过网关验签，
     * 因此必须在 claims 里显式带上类型，由网关区分。
     *
     * @param userType {@link #USER_TYPE_ADMIN} 或 {@link #USER_TYPE_MEMBER}
     */
    public String generateToken(String username, String userType) {
        // key: 声明名称，value: 声明值
        Map<String, Object> claims = new HashMap<>();
        claims.put(CLAIM_KEY_USERNAME, username);
        claims.put(CLAIM_KEY_CREATED, new Date());
        if (userType != null) {
            claims.put(CLAIM_KEY_USER_TYPE, userType);
        }
        return generateToken(claims);
    }

    public String generateToken(Map<String, Object> claims) {
        return Jwts.builder()
                .claims(claims)
                .expiration(new Date(System.currentTimeMillis() + expiration * 1000))
                .signWith(secretKeys.get(0), Jwts.SIG.HS512)
                .compact();
    }
}