package com.macro.mall.component;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import com.macro.mall.common.constant.RbacCacheKeys;
import com.macro.mall.dao.UmsAdminRoleRelationDao;
import com.macro.mall.mapper.UmsAdminMapper;
import com.macro.mall.mapper.UmsResourceMapper;
import com.macro.mall.model.UmsAdmin;
import com.macro.mall.model.UmsAdminExample;
import com.macro.mall.model.UmsResource;
import com.macro.mall.model.UmsResourceExample;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;

/**
 * RBAC 权限数据发布者 —— 把「权限数据」从数据库搬到 Redis，供**网关**读取鉴权。
 *
 * <h3>为什么需要它（对应单体里的哪一段）</h3>
 * 单体时代这份数据在 <b>mall-admin 进程的内存里</b>：
 * 
 * <pre>
 * MallSecurityConfig.dynamicSecurityService()  → 读 ums_resource 全表 → Map&lt;url, "id:name"&gt;
 * DynamicSecurityMetadataSource                → @PostConstruct 加载；clearDataSource() 后懒加载重建
 * </pre>
 * 
 * 微服务里**网关不能查库**（要轻、要快、且不该依赖 mall-mbg），所以改由本服务
 * （RBAC 数据的属主）把它<b>发布到 Redis</b>，网关只读。
 *
 * <h3>发布两份数据</h3>
 * <table border="1">
 * <tr>
 * <th>Redis</th>
 * <th>结构</th>
 * <th>内容</th>
 * <th>对应单体</th>
 * </tr>
 * <tr>
 * <td>{@code ums:rbac:resourceMap}</td>
 * <td>Hash</td>
 * <td>url → "id:name"</td>
 * <td>DynamicSecurityMetadataSource 的内存 Map</td>
 * </tr>
 * <tr>
 * <td>{@code ums:rbac:perm:{username}}</td>
 * <td>Set</td>
 * <td>该用户拥有的 "id:name"</td>
 * <td>AdminUserDetails.getAuthorities()</td>
 * </tr>
 * </table>
 *
 * <h3>什么时候重建</h3>
 * <ul>
 * <li><b>启动</b>：{@link ApplicationReadyEvent} → 全量发布（网关可能在它之前就绪）</li>
 * <li><b>登录</b>：顺手刷新该用户的权限（新用户/改权限后，登录即生效）</li>
 * <li><b>资源/角色变更</b>：调用方显式触发（替代单体的 {@code clearDataSource()}）</li>
 * </ul>
 *
 * <p>
 * ⚠️ 本类**只依赖 Mapper / Dao**，不依赖任何 Service —— 避免与
 * {@code UmsAdminService}（它要调用本类）形成循环依赖。
 */
@Component
public class RbacDataPublisher {

    private static final Logger LOGGER = LoggerFactory.getLogger(RbacDataPublisher.class);

    /** 预热最大尝试次数（覆盖「Redis 比服务晚几秒就绪」这个常见场景） */
    private static final int PREHEAT_MAX_ATTEMPTS = 3;

    /** 预热重试间隔（毫秒） */
    private static final long PREHEAT_RETRY_INTERVAL_MS = 2000L;

    private final StringRedisTemplate stringRedisTemplate;
    private final UmsResourceMapper resourceMapper;
    private final UmsAdminMapper adminMapper;
    private final UmsAdminRoleRelationDao adminRoleRelationDao;

    public RbacDataPublisher(StringRedisTemplate stringRedisTemplate,
            UmsResourceMapper resourceMapper,
            UmsAdminMapper adminMapper,
            UmsAdminRoleRelationDao adminRoleRelationDao) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.resourceMapper = resourceMapper;
        this.adminMapper = adminMapper;
        this.adminRoleRelationDao = adminRoleRelationDao;
    }

    /**
     * 启动预热：网关只读 Redis，所以数据必须在处理第一个请求前就位。
     *
     * <p>
     * ★ <b>为什么要重试</b>：本方法是 {@link ApplicationReadyEvent} 监听器，触发时机在
     * 「服务已能接收请求」之后。若此时 Redis 还没就绪（部署时服务先于中间件起来很常见），
     * 一次性预热就会**永久失败**；而 Redis 里可能还留着**上一次进程**发布的旧数据，
     * 于是系统「看起来一切正常」，直到有人改了权限才发现不生效（见实施日志待办 43）。
     *
     * <p>
     * 重试 {@value #PREHEAT_MAX_ATTEMPTS} 次、间隔 {@value #PREHEAT_RETRY_INTERVAL_MS}ms。
     *
     * <p>
     * ⚠️ 即使全部失败也**不让服务启动失败** —— RBAC 只是鉴权数据，整个服务起不来代价更大。
     * 此时网关侧会因「缺少发布标记」而拒绝后台访问（fail-safe）并打出告警日志。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void init() {
        for (int attempt = 1; attempt <= PREHEAT_MAX_ATTEMPTS; attempt++) {
            try {
                refreshResourceMap();
                refreshAllUserPerms();
                if (attempt > 1) {
                    LOGGER.info("[rbac] 启动预热在第 {} 次尝试成功", attempt);
                }
                return;
            } catch (Exception e) {
                if (attempt == PREHEAT_MAX_ATTEMPTS) {
                    LOGGER.error("[rbac] 启动预热失败（已重试 {} 次）——网关侧后台鉴权将不可用！"
                            + "请确认 Redis 可用后重启本服务，或触发一次资源/角色变更以重建数据",
                            PREHEAT_MAX_ATTEMPTS, e);
                    return;
                }
                LOGGER.warn("[rbac] 启动预热第 {} 次失败，{}ms 后重试（常见原因：Redis 尚未就绪）",
                        attempt, PREHEAT_RETRY_INTERVAL_MS, e);
                if (!sleepBeforeRetry()) {
                    return;
                }
            }
        }
    }

    /** @return {@code false} 表示线程被中断，调用方应放弃重试 */
    private boolean sleepBeforeRetry() {
        try {
            Thread.sleep(PREHEAT_RETRY_INTERVAL_MS);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOGGER.warn("[rbac] 预热重试被中断，放弃重试");
            return false;
        }
    }

    /**
     * 重建「全局资源表」：Hash{ url → "id:name" }。
     * 对应单体的 {@code DynamicSecurityService.loadDataSource()}。
     */
    public void refreshResourceMap() {
        List<UmsResource> resources = resourceMapper.selectByExample(new UmsResourceExample());
        stringRedisTemplate.delete(RbacCacheKeys.RESOURCE_MAP);
        if (CollUtil.isEmpty(resources)) {
            LOGGER.warn("[rbac] 资源表为空，已清空 {}", RbacCacheKeys.RESOURCE_MAP);
            // ★ 空资源表是**合法状态**（没有任何接口需要权限校验）—— 仍然打上「已发布」标记，
            // 这样网关才能把「合法为空」与「发布端从未成功发布」区分开
            markResourceMapPublished();
            return;
        }
        Map<String, String> urlToPerm = resources.stream()
                .filter(r -> StrUtil.isNotBlank(r.getUrl()))
                // url 重复时保留第一个（单体是 put 覆盖，取最后一个；这里差异无实际影响）
                .collect(Collectors.toMap(UmsResource::getUrl,
                        r -> RbacCacheKeys.perm(r.getId(), r.getName()),
                        (a, b) -> a));
        stringRedisTemplate.opsForHash().putAll(RbacCacheKeys.RESOURCE_MAP, urlToPerm);
        markResourceMapPublished();
        LOGGER.info("[rbac] 已发布全局资源表：{} 条", urlToPerm.size());
    }

    /**
     * 打上「资源表已发布」标记（值 = 发布时的毫秒时间戳），供网关做 fail-safe 判断。
     *
     * @see RbacCacheKeys#RESOURCE_MAP_PUBLISHED
     */
    private void markResourceMapPublished() {
        stringRedisTemplate.opsForValue()
                .set(RbacCacheKeys.RESOURCE_MAP_PUBLISHED, String.valueOf(System.currentTimeMillis()));
    }

    /**
     * 重建**单个**管理员的权限集合：Set{ "id:name" }。
     * 对应单体的 {@code AdminUserDetails.getAuthorities()}（数据源是 role→resource 关系表）。
     */
    public void refreshUserPerm(String username) {
        if (StrUtil.isBlank(username)) {
            return;
        }
        String key = RbacCacheKeys.userPermKey(username);
        UmsAdmin admin = getAdminByUsername(username);
        if (admin == null) {
            // 不是后台管理员（比如前台会员）—— 确保没有残留的权限数据
            stringRedisTemplate.delete(key);
            return;
        }
        List<UmsResource> resources = adminRoleRelationDao.getResourceList(admin.getId());
        stringRedisTemplate.delete(key);
        if (CollUtil.isEmpty(resources)) {
            return;
        }
        Set<String> perms = resources.stream()
                .map(r -> RbacCacheKeys.perm(r.getId(), r.getName()))
                .collect(Collectors.toSet());
        stringRedisTemplate.opsForSet().add(key, perms.toArray(new String[0]));
    }

    /**
     * 全量重建所有管理员的权限集合。
     * 资源/角色变更会影响**多个**用户，逐个算太难，直接全量重建（管理员数量很少，成本可接受）。
     */
    public void refreshAllUserPerms() {
        // 先清旧的：管理员可能已被删除，且权限集合可能整体变小
        // ⚠️ 用了 KEYS（数据量小）；生产环境应换成 SCAN
        Set<String> oldKeys = stringRedisTemplate.keys(RbacCacheKeys.USER_PERM_PREFIX + "*");
        if (CollUtil.isNotEmpty(oldKeys)) {
            stringRedisTemplate.delete(oldKeys);
        }
        List<UmsAdmin> admins = adminMapper.selectByExample(new UmsAdminExample());
        for (UmsAdmin admin : admins) {
            refreshUserPerm(admin.getUsername());
        }
        LOGGER.info("[rbac] 已发布 {} 个管理员的权限集合", admins.size());
    }

    /**
     * 按 adminId 重建（Controller 场景手上只有 id，没有 username）。
     */
    public void refreshUserPerm(Long adminId) {
        if (adminId == null) {
            return;
        }
        UmsAdmin admin = adminMapper.selectByPrimaryKey(adminId);
        if (admin != null) {
            refreshUserPerm(admin.getUsername());
        }
    }

    private UmsAdmin getAdminByUsername(String username) {
        UmsAdminExample example = new UmsAdminExample();
        example.createCriteria().andUsernameEqualTo(username);
        List<UmsAdmin> list = adminMapper.selectByExample(example);
        return CollUtil.isEmpty(list) ? null : list.get(0);
    }
}