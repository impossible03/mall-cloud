package com.macro.mall.infrastructure.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.repository.config.EnableMongoRepositories;

/**
 * MongoDB 仓储扫描配置。
 *
 * <p>★ 为什么需要显式声明（单体里没有这个类）：
 * Spring Boot 的 {@code MongoRepositoriesAutoConfiguration} 是按
 * {@code @AutoConfigurationPackage} 注册的包来扫仓储接口的 —— 而那个包 =
 * **{@code @SpringBootApplication} 启动类所在的包**（这里是 {@code com.macro.mall.order}）。
 *
 * <p>⚠️ 关键点：{@code @SpringBootApplication(scanBasePackages = "com.macro.mall")}
 * **管不到它** —— {@code scanBasePackages} 只影响 {@code @ComponentScan}（Bean 扫描），
 * 不影响 Spring Data 的仓储扫描。所以搬过来的
 * {@code com.macro.mall.infrastructure.persistence.mongo} 下的 3 个仓储接口不会被注册，
 * 启动时报 {@code required a bean of type '...MemberBrandAttentionRepository' that could not be found}。
 *
 * <p>单体时代没问题，是因为 {@code MallPortalApplication} 恰好就在 {@code com.macro.mall.portal} 包下，
 * 仓储作为它的子包被自动覆盖了。
 *
 * <p>这与本服务的 MyBatis 处理方式是同一思路：**合并多个单体模块后，所有「按包扫描」的配置
 * 都要显式合并两边的包名**（MyBatis 用 {@code @MapperScan}，Spring Data 用 {@code @EnableXxxRepositories}）。
 */
@Configuration
@EnableMongoRepositories(basePackages = "com.macro.mall.infrastructure.persistence.mongo")
public class MongoRepositoryConfig {
}