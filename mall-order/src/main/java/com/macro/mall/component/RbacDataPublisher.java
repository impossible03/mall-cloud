package com.macro.mall.component;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.macro.mall.common.constant.RbacCacheKeys;
import com.macro.mall.dao.UmsAdminRoleRelationDao;
import com.macro.mall.mapper.UmsAdminMapper;
import com.macro.mall.mapper.UmsResourceMapper;
import com.macro.mall.model.UmsAdmin;
import com.macro.mall.model.UmsAdminExample;
import com.macro.mall.model.UmsResource;
import com.macro.mall.model.UmsResourceExample;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * RBAC 权限数据发布者 —— 把「权限数据」从数据库搬到 Redis，供**网关**读取鉴权。
 *
 * <h3>为什么需要它（对应单体里的哪一段）</h3>
 * 单体时代这份数据在 <b>mall-admin 进程的内存里</b>：
 * <pre>
 * MallSecurityConfig.dynamicSecurityService()  → 读 ums_resource 全表 → Map&lt;url, "id:name"&gt;
 * DynamicSecurityMetadataSource                → @PostConstruct 加载；clearDataSource() 后懒加载重建
 * </pre>
 * 微服务里**网关不能查库**（要轻、要快、且不该依赖 mall-mbg），所以改由本服务
 * （RBAC 数据的属主）把它<b>发布到 Redis</b>，网关只读。
 *
 * <h3>发布两份数据</h3>
 * <table border="1">
 *   <tr><th>Redis</th><th>结构</th><th>内容</th><th>对应单体</th></tr>
 *   <tr><td>{@code ums:rbac:resourceMap}</td><td>Hash</td><td>url → "id:name"</td>
 *       <td>DynamicSecurityMetadataSource 的内存 Map</td></tr>
 *   <tr><td>{@code ums:rbac:perm:{username}}</td><td>Set</td><td>该用户拥有的 "id:name"</td>
 *       <td>AdminUserDetails.getAuthorities()</td></tr>
 * </table>
 *
 * <h3>什么时候重建</h3>
 * <ul>
 *   <li><b>启动</b>：{@link ApplicationReadyEvent} → 全量发布（网关可能在它之前就绪）</li>
 *   <li><b>登录</b>：顺手刷新该用户的权限（新用户/改权限后，登录即生效）</li>
 *   <li><b>资源/角色变更</b>：调用方显式触发（替代单体的 {@code clearDataSource()}）</li>
 * </ul>
 *
 * <p>⚠️ 本类**只依赖 Mapper / Dao**，不依赖任何 Service —— 避免与
 * {@code UmsAdminService}（它要调用本类）形成循环依赖。
 */
@Component
public class RbacDataPublisher {

    private static final Logger LOGGER = LoggerFactory.getLogger(RbacDataPublisher.class);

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

    /** 启动预热：网关只读 Redis，所以数据必须在处理第一个请求前就位 */
    @EventListener(ApplicationReadyEvent.class)
    public void init() {
        try {
            refreshResourceMap();
            refreshAllUserPerms();
        } catch (Exception e) {
            // 预热失败不该让服务起不来（比如 Redis 临时不可用）—— 鉴权失败会体现为 403，可重试
            LOGGER.error("[rbac] 启动预热失败，网关侧鉴权将不可用", e);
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
            return;
        }
        Map<String, String> urlToPerm = resources.stream()
                .filter(r -> StrUtil.isNotBlank(r.getUrl()))
                // url 重复时保留第一个（单体是 put 覆盖，取最后一个；这里差异无实际影响）
                .collect(Collectors.toMap(UmsResource::getUrl,
                        r -> RbacCacheKeys.perm(r.getId(), r.getName()),
                        (a, b) -> a));
        stringRedisTemplate.opsForHash().putAll(RbacCacheKeys.RESOURCE_MAP, urlToPerm);
        LOGGER.info("[rbac] 已发布全局资源表：{} 条", urlToPerm.size());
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