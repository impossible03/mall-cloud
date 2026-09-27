package com.macro.mall.common.constant;

/**
 * RBAC 权限数据的 Redis key 与权限串格式（**网关与 mall-order 共用的契约**）。
 *
 * <p>为什么放在 mall-common-core：这两个服务都要用 ——
 * <ul>
 *   <li><b>mall-order</b>（RBAC 数据的"属主"）：从 <code>ums_resource</code> / 角色关系表
 *       算出权限数据后<b>写入</b> Redis</li>
 *   <li><b>mall-gateway</b>：<b>读取</b>这些数据做鉴权（网关不查库、不引 mall-mbg）</li>
 * </ul>
 *
 * <p>★ 为什么要造新的 key 而不是复用单体的 <code>ums:resourceList:{adminId}</code>：
 * <ol>
 *   <li>单体那两个 key 存的是 <b>Java 对象</b>（带 {@code @class} 的 JSON），
 *       网关要反序列化就得依赖 <code>mall-mbg</code> —— 而它会经 mall-common 带进
 *       <code>spring-boot-starter-web</code>，<b>Servlet 栈会污染 WebFlux 网关</b>。
 *       所以这里用<b>纯字符串结构</b>（Hash / Set），网关零业务类依赖。</li>
 *   <li>过渡期单体与微服务<b>共用同一个 Redis</b>，用新前缀可避免互相污染。</li>
 * </ol>
 */
public class RbacCacheKeys {

    /** 全局资源表：Hash，field = url（Ant 风格），value = 权限串（见 {@link #perm(Long, String)}） */
    public static final String RESOURCE_MAP = "ums:rbac:resourceMap";

    /** 用户权限集合前缀：Set，成员 = 权限串 */
    public static final String USER_PERM_PREFIX = "ums:rbac:perm:";

    /** 权限串分隔符 —— 与单体 {@code AdminUserDetails} 的 {@code id + ":" + name} 完全一致 */
    public static final String PERM_SEPARATOR = ":";

    /** 用户权限集合的 key */
    public static String userPermKey(String username) {
        return USER_PERM_PREFIX + username;
    }

    /**
     * 权限串：{@code 资源id:资源名}，如 {@code "1:商品"}。
     * ★ 格式必须与单体 {@code AdminUserDetails.getAuthorities()} 一致，否则与既有数据对不上。
     */
    public static String perm(Long resourceId, String resourceName) {
        return resourceId + PERM_SEPARATOR + resourceName;
    }
}