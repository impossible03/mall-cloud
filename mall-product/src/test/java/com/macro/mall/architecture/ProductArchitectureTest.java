package com.macro.mall.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * mall-product 的包边界约束。
 *
 * <p>只约束两个稳定边界：
 * <ol>
 *   <li>portal 不能依赖 admin（前后台渠道隔离）；</li>
 *   <li>admin/portal Controller 不能直接依赖 Mapper/持久化实现。</li>
 * </ol>
 *
 * <p>internal.controller 下的 CouponInternalController、ProductInternalController
 * 是服务间数据访问型接口，允许直接使用 Mapper，因此不在规则范围内。
 */
@AnalyzeClasses(
        packages = "com.macro.mall",
        importOptions = ImportOption.DoNotIncludeTests.class
)
public class ProductArchitectureTest {

    @ArchTest
    static final ArchRule portal_should_not_depend_on_admin =
            noClasses()
                    .that().resideInAPackage("..portal..")
                    .should().dependOnClassesThat()
                    .resideInAPackage("..admin..");

    @ArchTest
    static final ArchRule admin_and_portal_controllers_should_not_depend_on_mapper =
            noClasses()
                    .that().resideInAnyPackage("..admin.controller..", "..portal.controller..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage("..mapper..", "..persistence.mybatis..");
}
