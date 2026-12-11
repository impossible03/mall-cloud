package com.macro.mall.infrastructure.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * MyBatis 相关配置。
 *
 * <p>本服务合并了 admin / portal 两边的代码，自定义 DAO 统一收敛到
 * {@code com.macro.mall.infrastructure.persistence.mybatis}，因此只需要扫描这一个包。
 */
@Configuration
@EnableTransactionManagement
// ★ Outbox 的 Mapper 放在独立子包 infrastructure.outbox.mapper。
// ⚠️ 扫描范围只能到 .mapper 子包，不能写 infrastructure.outbox —— 那会把包内的
// 基础设施接口 OutboxHandler 也注册成 Mapper，注入 List<OutboxHandler> 时拿到代理对象，
// 启动即报 Invalid bound statement (not found)。约定：Mapper 一律放 .mapper 子包。
@MapperScan({ "com.macro.mall.mapper",
                "com.macro.mall.infrastructure.persistence.mybatis",
                "com.macro.mall.infrastructure.outbox.mapper" })
public class MyBatisConfig {
}
