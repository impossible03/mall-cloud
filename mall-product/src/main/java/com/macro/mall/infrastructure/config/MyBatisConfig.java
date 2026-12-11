package com.macro.mall.infrastructure.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * MyBatis 相关配置。
 *
 * <p>本服务合并了 admin / portal 两边的商品域代码，自定义 DAO 统一收敛到
 * {@code com.macro.mall.infrastructure.persistence.mybatis}，因此只需要扫描这一个包。
 */
@Configuration
@EnableTransactionManagement
@MapperScan({ "com.macro.mall.mapper",
                "com.macro.mall.infrastructure.persistence.mybatis" })
public class MyBatisConfig {
}
