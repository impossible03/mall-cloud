package com.macro.mall.admin.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.github.pagehelper.PageHelper;
import com.macro.mall.common.config.JwtProperties;
import com.macro.mall.common.exception.Asserts;
import com.macro.mall.common.util.JwtUtil;
import com.macro.mall.common.service.CacheTemplate;
import com.macro.mall.common.util.RequestUtil;
import com.macro.mall.infrastructure.component.RbacDataPublisher;
import com.macro.mall.infrastructure.persistence.mybatis.UmsAdminRoleRelationDao;
import com.macro.mall.admin.dto.UmsAdminParam;
import com.macro.mall.admin.dto.UpdateAdminPasswordParam;
import com.macro.mall.mapper.UmsAdminLoginLogMapper;
import com.macro.mall.mapper.UmsAdminMapper;
import com.macro.mall.mapper.UmsAdminRoleRelationMapper;
import com.macro.mall.model.*;
import com.macro.mall.infrastructure.security.util.SpringUtil;
import com.macro.mall.admin.service.UmsAdminCacheService;
import com.macro.mall.admin.service.UmsAdminService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import io.jsonwebtoken.Claims;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * 后台用户管理Service实现类
 * Created by macro on 2018/4/26.
 */
@Service
public class UmsAdminServiceImpl implements UmsAdminService {
    private static final Logger LOGGER = LoggerFactory.getLogger(UmsAdminServiceImpl.class);
    /** JWT 签发（mall-common-core，格式与单体 JwtTokenUtil 一致，网关可直接验签） */
    @Autowired
    private JwtUtil jwtUtil;
    @Autowired
    private JwtProperties jwtProperties;
    @Autowired
    private PasswordEncoder passwordEncoder;
    /** 登录时刷新该用户在 Redis 里的权限集合（供网关鉴权） */
    @Autowired
    private RbacDataPublisher rbacDataPublisher;
    @Autowired
    private UmsAdminMapper adminMapper;
    @Autowired
    private UmsAdminRoleRelationMapper adminRoleRelationMapper;
    @Autowired
    private UmsAdminRoleRelationDao adminRoleRelationDao;
    @Autowired
    private UmsAdminLoginLogMapper loginLogMapper;

    /**
     * 优化：提取模板
     */
    @Override
    public UmsAdmin getAdminByUsername(String username) {
        String cacheKey = "admin:username:" + username;
        return CacheTemplate.get(
                cacheKey,
                () -> getCacheService().getAdmin(username),
                () -> {
                    UmsAdminExample example = new UmsAdminExample();
                    example.createCriteria().andUsernameEqualTo(username);
                    List<UmsAdmin> adminList = adminMapper.selectByExample(example);
                    return (adminList != null && !adminList.isEmpty()) ? adminList.get(0) : null;
                },
                getCacheService()::setAdmin);
    }

    @Override
    public UmsAdmin register(UmsAdminParam umsAdminParam) {
        UmsAdmin umsAdmin = new UmsAdmin();
        BeanUtils.copyProperties(umsAdminParam, umsAdmin);
        umsAdmin.setCreateTime(new Date());
        umsAdmin.setStatus(1);
        // 查询是否有相同用户名的用户
        UmsAdminExample example = new UmsAdminExample();
        example.createCriteria().andUsernameEqualTo(umsAdmin.getUsername());
        List<UmsAdmin> umsAdminList = adminMapper.selectByExample(example);
        if (!umsAdminList.isEmpty()) {
            return null;
        }
        // 将密码进行加密操作
        String encodePassword = passwordEncoder.encode(umsAdmin.getPassword());
        umsAdmin.setPassword(encodePassword);
        adminMapper.insert(umsAdmin);
        return umsAdmin;
    }

    @Override
    public String login(String username, String password) {
        // ★ 微服务版登录：不再走 Spring Security 的 AuthenticationManager / SecurityContextHolder
        // （鉴权已上移到网关），改成「查库 + BCrypt 校验 + 共用 JwtUtil 签发」三步
        UmsAdmin admin = getAdminByUsername(username);
        if (admin == null) {
            Asserts.fail("用户名或密码错误");
        }
        if (!passwordEncoder.matches(password, admin.getPassword())) {
            Asserts.fail("密码不正确");
        }
        if (admin.getStatus() != 1) {
            Asserts.fail("帐号已被禁用");
        }
        // 签发 token（格式与单体一致：sub=用户名），由网关验签后注入 X-User-Name
        // ★ 带上 userType：合并成一个服务后前后台共用密钥，必须靠它区分身份
        String token = jwtUtil.generateToken(username, JwtUtil.USER_TYPE_ADMIN);
        insertLoginLog(username);
        // ★ 顺手刷新该用户在 Redis 的权限集合：新用户、或刚改过角色/资源 → 登录即生效
        rbacDataPublisher.refreshUserPerm(username);
        return token;
    }

    /**
     * 添加登录记录
     * 
     * @param username 用户名
     */
    private void insertLoginLog(String username) {
        UmsAdmin admin = getAdminByUsername(username);
        if (admin == null)
            return;
        UmsAdminLoginLog loginLog = new UmsAdminLoginLog();
        loginLog.setAdminId(admin.getId());
        loginLog.setCreateTime(new Date());
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        HttpServletRequest request = attributes.getRequest();
        loginLog.setIp(RequestUtil.getRequestIp(request));
        loginLogMapper.insert(loginLog);
    }

    /**
     * 根据用户名修改登录时间
     */
    private void updateLoginTimeByUsername(String username) {
        UmsAdmin record = new UmsAdmin();
        record.setLoginTime(new Date());
        UmsAdminExample example = new UmsAdminExample();
        example.createCriteria().andUsernameEqualTo(username);
        adminMapper.updateByExampleSelective(record, example);
    }

    @Override
    public String refreshToken(String oldToken) {
        // ★ 微服务版：只验「签名 + 未过期」，通过就重新签发一个
        // （单体里还有「30 分钟内刚刷新过则原样返回」的细节，这里从简）
        String token = oldToken;
        String prefix = jwtProperties.getTokenHead();
        if (token != null && token.startsWith(prefix)) {
            token = token.substring(prefix.length());
        }
        Claims claims = jwtUtil.parse(token);
        if (claims == null) {
            return null;
        }
        // ★ 刷新时必须带上 userType，否则刷新后网关认不出这是后台 token
        return jwtUtil.generateToken(claims.getSubject(),
                claims.get(JwtUtil.CLAIM_KEY_USER_TYPE, String.class));
    }

    @Override
    public UmsAdmin getItem(Long id) {
        return adminMapper.selectByPrimaryKey(id);
    }

    @Override
    public List<UmsAdmin> list(String keyword, Integer pageSize, Integer pageNum) {
        PageHelper.startPage(pageNum, pageSize);
        UmsAdminExample example = new UmsAdminExample();
        UmsAdminExample.Criteria criteria = example.createCriteria();
        if (!StrUtil.isEmpty(keyword)) {
            criteria.andUsernameLike("%" + keyword + "%");
            example.or(example.createCriteria().andNickNameLike("%" + keyword + "%"));
        }
        return adminMapper.selectByExample(example);
    }

    @Override
    public int update(Long id, UmsAdmin admin) {
        admin.setId(id);
        UmsAdmin rawAdmin = adminMapper.selectByPrimaryKey(id);
        if (rawAdmin.getPassword().equals(admin.getPassword())) {
            // 与原加密密码相同的不需要修改
            admin.setPassword(null);
        } else {
            // 与原加密密码不同的需要加密修改
            if (StrUtil.isEmpty(admin.getPassword())) {
                admin.setPassword(null);
            } else {
                admin.setPassword(passwordEncoder.encode(admin.getPassword()));
            }
        }
        int count = adminMapper.updateByPrimaryKeySelective(admin);
        getCacheService().delAdmin(id);
        return count;
    }

    @Override
    public int delete(Long id) {
        getCacheService().delAdmin(id);
        getCacheService().delResourceList(id);
        return adminMapper.deleteByPrimaryKey(id);
    }

    @Override
    public int updateRole(Long adminId, List<Long> roleIds) {
        int count = roleIds == null ? 0 : roleIds.size();
        // 先删除原来的关系
        UmsAdminRoleRelationExample adminRoleRelationExample = new UmsAdminRoleRelationExample();
        adminRoleRelationExample.createCriteria().andAdminIdEqualTo(adminId);
        adminRoleRelationMapper.deleteByExample(adminRoleRelationExample);
        // 建立新关系
        if (!CollectionUtils.isEmpty(roleIds)) {
            List<UmsAdminRoleRelation> list = new ArrayList<>();
            for (Long roleId : roleIds) {
                UmsAdminRoleRelation roleRelation = new UmsAdminRoleRelation();
                roleRelation.setAdminId(adminId);
                roleRelation.setRoleId(roleId);
                list.add(roleRelation);
            }
            adminRoleRelationDao.insertList(list);
        }
        getCacheService().delResourceList(adminId);
        return count;
    }

    @Override
    public List<UmsRole> getRoleList(Long adminId) {
        return adminRoleRelationDao.getRoleList(adminId);
    }

    @Override
    public List<UmsResource> getResourceList(Long adminId) {
        String cacheKey = "admin:resource:" + adminId;
        return CacheTemplate.get(
                cacheKey,
                () -> getCacheService().getResourceList(adminId),
                () -> adminRoleRelationDao.getResourceList(adminId),
                list -> getCacheService().setResourceList(adminId, list));
    }

    @Override
    public int updatePassword(UpdateAdminPasswordParam param) {
        /*
         * 重复多余
         * if(StrUtil.isEmpty(param.getUsername())
         * ||StrUtil.isEmpty(param.getOldPassword())
         * ||StrUtil.isEmpty(param.getNewPassword())){
         * return -1;
         * }
         */
        UmsAdminExample example = new UmsAdminExample();
        example.createCriteria().andUsernameEqualTo(param.getUsername());
        List<UmsAdmin> adminList = adminMapper.selectByExample(example);
        if (CollUtil.isEmpty(adminList)) {
            return -2;
        }
        UmsAdmin umsAdmin = adminList.get(0);
        if (!passwordEncoder.matches(param.getOldPassword(), umsAdmin.getPassword())) {
            return -3;
        }
        umsAdmin.setPassword(passwordEncoder.encode(param.getNewPassword()));
        adminMapper.updateByPrimaryKey(umsAdmin);
        getCacheService().delAdmin(umsAdmin.getId());
        return 1;
    }

    // ★ 已删除 loadUserByUsername(...)：那是给 Spring Security 的 UserDetailsService 用的。
    // 微服务里鉴权在网关（读 Redis 权限数据），登录也不再需要装配 UserDetails（见 login()）。

    @Override
    public UmsAdminCacheService getCacheService() {
        return SpringUtil.getBean(UmsAdminCacheService.class);
    }

    @Override
    public void logout(String username) {
        // 清空缓存中的用户相关数据
        UmsAdmin admin = getCacheService().getAdmin(username);
        getCacheService().delAdmin(admin.getId());
        getCacheService().delResourceList(admin.getId());
    }
}
