package com.macro.mall.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * MyBatis相关配置
 * Created by macro on 2019/4/8.
 *
 * <p>⚠️ 与单体里的同名类（mall-admin 的版本）**有一处不同**：多了 {@code com.macro.mall.portal.dao}。
 * <p>原因：这个服务同时承接了 mall-admin 与 mall-portal 两边的商品域代码 ——
 * 单体时代两个 app 各有自己的 MyBatisConfig、各自只扫自己的 DAO 包；
 * 合并到一个服务后，两边的 DAO 包都要扫。否则 portal 搬过来的 HomeDao / PortalProductDao
 * 不会注册成 bean，启动时报 {@code No qualifying bean of type '...HomeDao'}。
 *
 * <p>这就是「把多个单体模块合并进一个服务」的典型坑：**扫描范围要跟着包名走**。
 */
@Configuration
@EnableTransactionManagement
@MapperScan({"com.macro.mall.mapper", "com.macro.mall.dao", "com.macro.mall.portal.dao"})
public class MyBatisConfig {
}
