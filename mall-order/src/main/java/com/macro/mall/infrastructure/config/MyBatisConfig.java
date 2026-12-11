package com.macro.mall.infrastructure.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * MyBatis相关配置
 * Created by macro on 2019/4/8.
 *
 * <p>
 * ⚠️ 与单体里的同名类（mall-portal 的版本）**有一处不同**：多了 {@code com.macro.mall.dao}。
 * <p>
 * 原因：本服务同时承接了 mall-admin（后台的 Oms/Ums DAO 在 {@code com.macro.mall.dao}）
 * 与 mall-portal（订单/会员 DAO 在 {@code com.macro.mall.infrastructure.persistence.mybatis}）两边的代码，
 * 两边的 DAO 包都要扫 —— 单体时代两个 app 各有自己的 MyBatisConfig，合并后必须合并扫描范围。
 */
@Configuration
@EnableTransactionManagement
// ★ com.macro.mall.infrastructure.outbox.mapper：本地消息表（Outbox）的 Mapper 在这个**子包**里。
// ⚠️ 扫描范围只能到 .mapper 子包，不能写 com.macro.mall.infrastructure.outbox —— 那会把包内的
// 基础设施接口 OutboxHandler 也注册成 Mapper，注入 List<OutboxHandler> 时拿到代理对象，
// 启动即报 Invalid bound statement (not found)。约定：Mapper 一律放 .mapper 子包。
@MapperScan({ "com.macro.mall.mapper", "com.macro.mall.dao", "com.macro.mall.infrastructure.persistence.mybatis",
                "com.macro.mall.infrastructure.outbox.mapper" })
public class MyBatisConfig {
}
