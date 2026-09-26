package com.macro.mall.common.util;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 当前登录用户的读取工具（**微服务版**）。
 *
 * <p>单体时代用 Spring Security 的 {@code SecurityContextHolder} 拿"当前用户"——
 * 那是**线程绑定的安全上下文**；在微服务里既拿不到（鉴权已上移到网关），也不该有。
 *
 * <p>微服务版有两条来源，优先级从高到低：
 * <ol>
 *   <li><b>请求头</b>：网关的 {@code AuthGlobalFilter} 验签通过后，会把用户信息
 *       **set 进请求头**（{@code X-User-Name}）再转发 —— 下游服务直接读请求头即可</li>
 *   <li><b>显式传递</b>：异步任务 / 定时任务没有请求线程，主线程可先
 *       {@link #setUserName(String)} 传进去（⚠️ 用完必须 {@link #clear()}，
 *       否则线程池会串号 —— 这正是单体里 {@code SecurityContextHolder.setContext} 干的事）</li>
 * </ol>
 *
 * <p>⚠️ 前提是「请求经过网关」。直连服务端口时请求头不存在 → 返回 null（视为未登录）——
 * 这也正是生产环境必须「后端端口内网隔离、不对外暴露」的原因。
 */
public class UserContext {

    /** ★ 必须与网关 AuthGlobalFilter.HEADER_USER_NAME 保持一致 */
    public static final String HEADER_USER_NAME = "X-User-Name";

    /** 异步/定时任务里显式传递用户（线程池复用时务必 clear） */
    private static final ThreadLocal<String> USER_NAME_HOLDER = new ThreadLocal<>();

    /** 仅用于异步/定时任务：把当前用户显式传给子线程 */
    public static void setUserName(String userName) {
        USER_NAME_HOLDER.set(userName);
    }

    /** 清空显式传递的用户（异步任务结束时调用） */
    public static void clear() {
        USER_NAME_HOLDER.remove();
    }

    /** 取当前用户名；未登录或不在用户上下文里时返回 null */
    public static String getUserName() {
        String fromHolder = USER_NAME_HOLDER.get();
        if (fromHolder != null) {
            return fromHolder;
        }
        ServletRequestAttributes attributes =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return null;
        }
        HttpServletRequest request = attributes.getRequest();
        return request == null ? null : request.getHeader(HEADER_USER_NAME);
    }
}