package com.macro.mall.common.constant;

/**
 * RBAC 权限数据的 Redis key 与权限串格式（**网关与 mall-order 共用的契约**）。
 *
 * <p>
 * 为什么放在 mall-common-core：这两个服务都要用 ——
 * <ul>
 * <li><b>mall-order</b>（RBAC 数据的"属主"）：从 <code>ums_resource</code> / 角色关系表
 * 算出权限数据后<b>写入</b> Redis</li>
 * <li><b>mall-gateway</b>：<b>读取</b>这些数据做鉴权（网关不查库、不引 mall-mbg）</li>
 * </ul>
 *
 * <p>
 * ★ 为什么要造新的 key 而不是复用单体的 <code>ums:resourceList:{adminId}</code>：
 * <ol>
 * <li>单体那两个 key 存的是 <b>Java 对象</b>（带 {@code @class} 的 JSON），
 * 网关要反序列化就得依赖 <code>mall-mbg</code> —— 而它会经 mall-common 带进
 * <code>spring-boot-starter-web</code>，<b>Servlet 栈会污染 WebFlux 网关</b>。
 * 所以这里用<b>纯字符串结构</b>（Hash / Set），网关零业务类依赖。</li>
 * <li>过渡期单体与微服务<b>共用同一个 Redis</b>，用新前缀可避免互相污染。</li>
 * </ol>
 */
public class RbacCacheKeys {

    /** 全局资源表：Hash，field = url（Ant 风格），value = 权限串（见 {@link #perm(Long, String)}） */
    public static final String RESOURCE_MAP = "ums:rbac:resourceMap";

    /**
     * ★ 「资源表已发布」标记：String，值 = 发布时的毫秒时间戳。
     *
     * <p>
     * <b>为什么需要它</b>：Redis 的 {@code entries()} 对**不存在的 key** 返回空 Map 而不报错，
     * 所以网关无法区分下面两种情况：
     * <ul>
     * <li>「发布过，但确实没有任何资源需要权限校验」—— <b>合法状态，应当放行</b>（与单体语义一致）</li>
     * <li>「发布端从未成功发布过」—— <b>故障状态，不能放行</b></li>
     * </ul>
     *
     * <p>
     * 有了标记：**标记存在 = 发布成功过**；标记不存在 = 从未发布 → 网关 fail-safe 拒绝。
     * 注意资源表为空时**也会**打上标记（见 {@code RbacDataPublisher.refreshResourceMap()}）。
     *
     * <p>
     * ⚠️ 它只能识别「从未发布」；「发布过但数据陈旧」识别不了（见实施日志待办 43）。
     */
    public static final String RESOURCE_MAP_PUBLISHED = "ums:rbac:resourceMap:published";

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