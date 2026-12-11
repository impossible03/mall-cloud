package com.macro.mall.infrastructure.config;

import com.alibaba.csp.sentinel.slots.block.RuleConstant;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRule;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRuleManager;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

/**
 * Sentinel 熔断规则配置（针对本服务发起的 Feign 调用）。
 *
 * <h3>熔断 vs 降级：两者不是一回事</h3>
 * 
 * <pre>
 *   降级（fallback）：**已经失败了**，走兜底逻辑 —— 由 `fallbackFactory` 提供，不需要规则。
 *   熔断（DegradeRule）：**连续失败达到阈值后，主动不再调用**，直接走兜底。
 *
 *   只做降级不做熔断的问题：下游已经挂了，调用方还在**每个请求都真的去发一次网络调用**，
 *   每次都要等超时。在 QPS 高时，这些等待会迅速耗尽调用方的线程/连接数 ——
 *   于是「下游的故障」被放大成「上游也一起挂」= 雪崩。
 *   熔断的作用就是**在失败率超标时提前掐断**，把等待省掉。
 * </pre>
 *
 * <h3>★ 资源名怎么来的（这是个容易猜错的地方）</h3>
 * SCA 对 Feign 的资源命名规则是：**{@code HTTP方法:http://服务名/路径}}**。
 * <p>
 * 以 {@code ProductInternalClient} 为例，它声明了
 * {@code @FeignClient(name = "mall-product", path = "/internal/product")}
 * 且方法上是 {@code @PostMapping("/listByIds")}，拼出来的资源名就是：
 * 
 * <pre>
 *   POST:http://mall-product/internal/product/listByIds
 * </pre>
 * 
 * ⚠️ 注意两点：
 * <ol>
 * <li>协议头是 {@code http://}（不是 {@code lb://}），服务名照写；
 * <li>写错了**不会报错**，只是规则永远命不中 —— 又一个静默失效。
 * 核对办法：去 Dashboard 的「簇点链路」看真实的资源名（需要服务已注册到 Dashboard）。
 * </ol>
 *
 * <h3>为什么配的是「异常比例」而不是「慢调用比例」</h3>
 * 服务间内部调用的失败通常是**连接被拒 / 超时**（下游挂了或网络不通），
 * 这类失败会直接抛异常而不返回慢响应 —— 异常比例是最直接的信号。
 * 如果下游是「变慢但没挂」，才应该换成 {@code DEGRADE_GRADE_RT}（慢调用比例）。
 *
 * <p>
 * 与 {@code SentinelGatewayConfig} 同样的思路：这里提供**兜底规则**（纳入版本控制、
 * 重启不丢），Dashboard 可以在此基础上动态调整（但重启会回退到这份兜底值）。
 */
@Configuration
public class SentinelDegradeConfig {

    private static final Logger log = LoggerFactory.getLogger(SentinelDegradeConfig.class);

    /** 异常比例阈值：超过 50% 就熔断 */
    private static final double EXCEPTION_RATIO_THRESHOLD = 0.5;
    /** 熔断时长（秒）：熔断后 10 秒内不再真实调用，之后进入半开状态试探 */
    private static final int TIME_WINDOW_SECONDS = 10;
    /** 最少请求数：统计窗口内调用数不足这个值时**不熔断**（避免样本太少被"误判"） */
    private static final int MIN_REQUEST_AMOUNT = 5;
    /** 统计窗口时长（毫秒） */
    private static final int STAT_INTERVAL_MS = 10000;

    @PostConstruct
    public void initDegradeRules() {
        // ⚠️ 注意这里用 List —— 同为 Sentinel 的 RuleManager，签名并不统一：
        // 网关的 GatewayRuleManager.loadRules(Set<GatewayFlowRule>)
        // 本类 的 DegradeRuleManager.loadRules(List<DegradeRule>)
        // 一个是 Set 一个是 List，照抄另一处会编译不过（踩过）。
        List<DegradeRule> rules = new ArrayList<>();
        // 商品批量查询：购物车 / 促销算价 / 会员收藏浏览都依赖它，是最关键的读接口
        rules.add(buildRule("POST:http://mall-product/internal/product/listByIds"));
        // 商品规格属性查询
        rules.add(buildRule("POST:http://mall-product/internal/product/listAttributeByCategoryIds"));
        // 券模板查询：我的优惠券 / 确认单可用券
        rules.add(buildRule("POST:http://mall-product/internal/coupon/listByIds"));
        DegradeRuleManager.loadRules(rules);
        log.info("[sentinel] 熔断规则已加载 {} 条（异常比例 > {}%，最少 {} 次请求，熔断 {} 秒）",
                rules.size(), EXCEPTION_RATIO_THRESHOLD, MIN_REQUEST_AMOUNT, TIME_WINDOW_SECONDS);
    }

    /**
     * 构造一条「异常比例」熔断规则
     */
    private DegradeRule buildRule(String resource) {
        return new DegradeRule(resource)
                // 熔断策略：异常比例（另有 慢调用比例 / 异常数）
                .setGrade(RuleConstant.DEGRADE_GRADE_EXCEPTION_RATIO)
                .setCount(EXCEPTION_RATIO_THRESHOLD)
                .setTimeWindow(TIME_WINDOW_SECONDS)
                .setMinRequestAmount(MIN_REQUEST_AMOUNT)
                .setStatIntervalMs(STAT_INTERVAL_MS);
    }
}
