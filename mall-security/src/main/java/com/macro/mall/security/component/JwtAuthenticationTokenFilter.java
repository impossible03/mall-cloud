package com.macro.mall.security.component;

import com.macro.mall.security.util.JwtTokenUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * JWT登录授权过滤器
 * Created by macro on 2018/4/26.
 */
public class JwtAuthenticationTokenFilter extends OncePerRequestFilter {
    private static final Logger LOGGER = LoggerFactory.getLogger(JwtAuthenticationTokenFilter.class);
    @Autowired
    private UserDetailsService userDetailsService;
    @Autowired
    private JwtTokenUtil jwtTokenUtil;
    @Value("${jwt.tokenHeader}")
    private String tokenHeader;
    @Value("${jwt.tokenHead}")
    private String tokenHead;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain chain
    ) throws ServletException, IOException {

        // 1. 从请求头获取 Authorization 头
        String authHeader = request.getHeader(this.tokenHeader);

        // 2. 判断头是否存在，并且以 "Bearer " 开头
        if (authHeader != null && authHeader.startsWith(this.tokenHead)) {

            // 3. 截取掉 "Bearer " 前缀，拿到真正的 JWT token
            String authToken = authHeader.substring(this.tokenHead.length());

            // 4. 从 token 中解析出用户名
            String username = jwtTokenUtil.getUserNameFromToken(authToken);
            LOGGER.info("checking username:{}", username);

            // 5. 用户名不为空 + 上下文还没认证（避免重复登录）
            if (username != null && SecurityContextHolder.getContext().getAuthentication() == null) {

                // 6. 根据用户名加载用户信息（权限、密码等）
                UserDetails userDetails = this.userDetailsService.loadUserByUsername(username);

                // 7. 校验 token 是否有效（是否过期、签名是否正确）
                if (jwtTokenUtil.validateToken(authToken, userDetails)) {

                    // 8. 构建 Spring Security 认证对象
                    UsernamePasswordAuthenticationToken authentication =
                            new UsernamePasswordAuthenticationToken(
                                    userDetails,
                                    null,
                                    userDetails.getAuthorities()
                            );

                    // 9. 设置请求详情（IP、Session 等）
                    authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

                    LOGGER.info("authenticated user:{}", username);

                    // 10. 把认证信息存入 Security 上下文
                    // 之后整个请求周期内，SecurityContext 都能拿到当前用户
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                }
            }
        }

        // 11. 放行请求，继续执行后面的过滤器/接口
        chain.doFilter(request, response);
    }
}
