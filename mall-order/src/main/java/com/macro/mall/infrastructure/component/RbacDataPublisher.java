package com.macro.mall.infrastructure.component;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.macro.mall.common.constant.RbacCacheKeys;
import com.macro.mall.infrastructure.persistence.mybatis.UmsAdminRoleRelationDao;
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

    /**
     * ★ RBAC 数据的 TTL（小时）—— 「陈旧数据不可能长期存在」的实现基础。
     *
     * <p>
     * 定时续期（见 {@link #renew()}）会不断刷新它，所以**正常运行时数据永不过期**；
     * 一旦**续期停止**（本服务挂了、或长期连不上 Redis），到期后 key 自动消失
     * → 网关的「发布标记缺失」检查触发 → **拒绝 + 告警**。
     *
     * <p>
     * 对比修复前：数据 `TTL = -1`（永不过期），所以哪怕发布端早就故障了，
     * 网关照旧拿旧数据放行，**故障被永久掩盖**。
     */
    private static final long RBAC_TTL_HOURS = 1L;

    /**
     * 续期间隔（毫秒）—— 取 TTL 的 1/6，允许连续失败 6 轮才过期，容错充足。
     */
    private static final long RENEW_INTERVAL_MS = 10 * 60 * 1000L;

    /**
     * 重建资源表时使用的**临时 key**：数据先写它，再 `RENAME` 成正式 key。
     * {@code RENAME} 是原子的，所以网关永远看不到「资源表被删空」的中间态
     * —— 否则那个瞬间会被判成「未配置资源」而**放行**。
     */
    private static final String RESOURCE_MAP_TMP = RbacCacheKeys.RESOURCE_MAP + ":tmp";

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
                int resourceCount = refreshResourceMap();
                int adminCount = refreshAllUserPerms();
                LOGGER.info("[rbac] 启动预热完成（第 {} 次尝试）：资源表 {} 条、管理员 {} 个",
                        attempt, resourceCount, adminCount);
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
     * ★ 定时续期：重建 RBAC 数据并刷新 TTL，让「陈旧数据不可能长期存在」。
     *
     * <p>
     * 两个作用：
     * <ol>
     * <li><b>续 TTL</b>：正常运行时数据永不过期；一旦本服务**停止续期**
     * （进程挂了、或长期连不上 Redis），{@value #RBAC_TTL_HOURS} 小时后 key 到期
     * → 网关 fail-safe 拒绝 + 告警。**这是「病」能被发现的机制。**</li>
     * <li><b>顺手重建数据</b>：覆盖「改资源时恰好 Redis 不可用 → 那次刷新失败、
     * 之后没人补」的场景 —— 每 {@value #RENEW_INTERVAL_MS}ms 自愈一次。</li>
     * </ol>
     *
     * <p>
     * 失败只记 WARN、不重试（下一轮 10 分钟后会再试；期间数据仍在 TTL 内，网关照常可用）。
     */
    @Scheduled(fixedDelay = RENEW_INTERVAL_MS)
    public void renew() {
        try {
            refreshResourceMap();
            refreshAllUserPerms();
            LOGGER.debug("[rbac] 定时续期完成");
        } catch (Exception e) {
            LOGGER.warn("[rbac] 定时续期失败，{}ms 后下一轮会再试（期间数据仍在 TTL 内，网关可继续用）",
                    RENEW_INTERVAL_MS, e);
        }
    }

    /**
     * 重建「全局资源表」：Hash{ url → "id:name" }。
     * 对应单体的 {@code DynamicSecurityService.loadDataSource()}。
     *
     * <p>
     * ★ 用「写临时 key → {@code RENAME} 原子替换」，而不是原先的「先 delete 再 putAll」：
     * 后者在两步之间存在一个「资源表为空」的瞬间，网关会把空表判成「未配置资源」而**放行**。
     * 本方法现在由 {@link #renew()} 每 10 分钟调用一次，那个窗口会被**反复制造**出来
     * —— 必须在引入定时续期的同时消除它（否则修一个洞、开一个洞）。
     *
     * <p>
     * 数据与「发布标记」都带 {@value #RBAC_TTL_HOURS} 小时 TTL：续期停止后会自动消失。
     *
     * @return 发布的资源条数（0 = 资源表为空，属合法状态）
     */
    public int refreshResourceMap() {
        List<UmsResource> resources = resourceMapper.selectByExample(new UmsResourceExample());
        Map<String, String> urlToPerm = resources.stream()
                .filter(r -> StrUtil.isNotBlank(r.getUrl()))
                // url 重复时保留第一个（单体是 put 覆盖，取最后一个；这里差异无实际影响）
                .collect(Collectors.toMap(UmsResource::getUrl,
                        r -> RbacCacheKeys.perm(r.getId(), r.getName()),
                        (a, b) -> a));
        if (urlToPerm.isEmpty()) {
            // ★ 空资源表是**合法状态**（没有任何接口需要权限校验）—— 清掉数据，但仍打发布标记，
            // 这样网关才能把「合法为空」与「发布端从未成功发布」区分开
            stringRedisTemplate.delete(RbacCacheKeys.RESOURCE_MAP);
            markResourceMapPublished();
            LOGGER.debug("[rbac] 资源表为空，已清空 {}", RbacCacheKeys.RESOURCE_MAP);
            return 0;
        }
        stringRedisTemplate.delete(RESOURCE_MAP_TMP);
        stringRedisTemplate.opsForHash().putAll(RESOURCE_MAP_TMP, urlToPerm);
        stringRedisTemplate.expire(RESOURCE_MAP_TMP, RBAC_TTL_HOURS, TimeUnit.HOURS);
        // ★ RENAME 原子：网关要么看到完整旧数据、要么看到完整新数据，不存在「空表」中间态
        stringRedisTemplate.rename(RESOURCE_MAP_TMP, RbacCacheKeys.RESOURCE_MAP);
        markResourceMapPublished();
        LOGGER.debug("[rbac] 已发布全局资源表：{} 条", urlToPerm.size());
        return urlToPerm.size();
    }

    /**
     * 打上「资源表已发布」标记（值 = 发布时的毫秒时间戳），供网关做 fail-safe 判断。
     *
     * <p>
     * 带 {@value #RBAC_TTL_HOURS} 小时 TTL：续期会不断刷新它；一旦续期停止，
     * 到期后网关就会 fail-safe 拒绝（而不是继续用旧数据 —— 这正是修复前的病根）。
     *
     * @see RbacCacheKeys#RESOURCE_MAP_PUBLISHED
     */
    private void markResourceMapPublished() {
        stringRedisTemplate.opsForValue().set(RbacCacheKeys.RESOURCE_MAP_PUBLISHED,
                String.valueOf(System.currentTimeMillis()), RBAC_TTL_HOURS, TimeUnit.HOURS);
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
        // 权限集合也带 TTL：保证「续期停止」后不会长期残留
        // （否则被删除的管理员可能靠残留的权限 key 继续被放行）
        stringRedisTemplate.expire(key, RBAC_TTL_HOURS, TimeUnit.HOURS);
    }

    /**
     * 全量重建所有管理员的权限集合。
     * 资源/角色变更会影响**多个**用户，逐个算太难，直接全量重建（管理员数量很少，成本可接受）。
     *
     * @return 重建的管理员个数
     */
    public int refreshAllUserPerms() {
        // 先清旧的：管理员可能已被删除，且权限集合可能整体变小
        // ★ 用 SCAN 而不是 KEYS：KEYS 是 O(N) 的阻塞命令；本方法现在由 renew() 每 10 分钟调一次，
        // 不能周期性执行阻塞命令（原代码是 KEYS + 一句"生产应换 SCAN"的 TODO，这里一并落地）
        Set<String> oldKeys = new HashSet<>();
        ScanOptions options = ScanOptions.scanOptions()
                .match(RbacCacheKeys.USER_PERM_PREFIX + "*")
                .count(100)
                .build();
        try (Cursor<String> cursor = stringRedisTemplate.scan(options)) {
            while (cursor.hasNext()) {
                oldKeys.add(cursor.next());
            }
        }
        if (CollUtil.isNotEmpty(oldKeys)) {
            stringRedisTemplate.delete(oldKeys);
        }
        List<UmsAdmin> admins = adminMapper.selectByExample(new UmsAdminExample());
        for (UmsAdmin admin : admins) {
            refreshUserPerm(admin.getUsername());
        }
        LOGGER.debug("[rbac] 已发布 {} 个管理员的权限集合", admins.size());
        return admins.size();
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