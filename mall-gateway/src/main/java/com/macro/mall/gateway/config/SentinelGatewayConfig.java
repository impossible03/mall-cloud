package com.macro.mall.gateway.config;

import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayFlowRule;
import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayRuleManager;
import com.alibaba.csp.sentinel.slots.block.RuleConstant;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.context.environment.EnvironmentChangeEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Set;

/**
 * Sentinel 网关流控规则的「加载 + 动态刷新」。
 *
 * <h3>这个类做三件事</h3>
 * <ol>
 * <li><b>启动时</b>读配置 → 打包成规则 → 推给
 * Sentinel（{@link GatewayRuleManager#loadRules}）；</li>
 * <li><b>配置变更时</b>重新做一遍上面的事（这才是「动态刷新」）；</li>
 * <li>每次加载都打日志 —— 让"规则生效"这件事**可观测**（否则又是个静默行为）。</li>
 * </ol>
 *
 * <h3>★ 为什么不用 {@code @Value}，改用 {@link Environment}</h3>
 * 
 * <pre>
 *   @Value 只在**对象创建时**注入一次，之后字段值就固定了。
 *   所以配置中心改了值、Spring 的 Environment 也更新了，但这个字段还是旧值 ——
 *   没人给它重新赋值，规则自然也不会重载。
 *
 *   Environment 则是"每次调用都现查"，拿到的永远是最新值 → 重新 loadRules 才能生效。
 * </pre>
 *
 * <h3>★ 为什么不用 {@code @RefreshScope}（课本上的标准答案）</h3>
 * {@code @RefreshScope} 的思路是「配置变了就重建整个 bean」，再靠 {@code @PostConstruct} 重跑一次。
 * 但它是个**懒加载代理**，{@code @PostConstruct} 究竟何时执行并不直观，
 * 而这个类要的是「配置变 → 立刻重新推规则」这个**副作用**。
 * 用事件监听把意图显式写出来，还能打日志证明它真被触发过 ——
 * 对"静默失效"高发的这类配置（见笔记教训二十七），**可观测性比写法简洁更重要**。
 *
 * <h3>事件的来源</h3>
 * Spring Cloud Nacos 在**配置变更**时会发布 {@link EnvironmentChangeEvent}，
 * 事件里带着本次变化的 key 集合（{@code getKeys()}）。
 * 我们据此判断「变的是不是我关心的配置」，避免无谓重载
 * —— 比如数据库连接变了也触发重载规则，纯属浪费。
 *
 * <h3>规则的两个来源</h3>
 * 本类是「代码兜底」那一半：保证任何情况下都有一份可用规则（重启不丢）。
 * Dashboard 推送的规则优先级更高，但默认只存内存、重启会退回本类加载的值。
 * 现在又多了第三层：<b>Nacos 配置</b>（优先级高于本地 application.yml）——
 * 所以阈值的最终来源顺序是：<b>Dashboard &gt; Nacos &gt; 本地 yml 默认值</b>。
 */
@Component
public class SentinelGatewayConfig implements ApplicationListener<EnvironmentChangeEvent> {

    private static final Logger log = LoggerFactory.getLogger(SentinelGatewayConfig.class);

    /** 阈值配置的 key 前缀：只有变了这个前缀下的 key 才需要重载规则 */
    private static final String CONFIG_KEY_PREFIX = "secure.sentinel.gateway";

    private final Environment environment;

    public SentinelGatewayConfig(Environment environment) {
        this.environment = environment;
    }

    /**
     * 启动时加载一次规则
     */
    @PostConstruct
    public void init() {
        refreshRules();
    }

    /**
     * ★ 动态刷新的入口：Nacos 配置变更 → Spring 发布事件 → 这里被调用
     */
    @Override
    public void onApplicationEvent(EnvironmentChangeEvent event) {
        boolean thresholdChanged = event.getKeys().stream()
                .anyMatch(key -> key.startsWith(CONFIG_KEY_PREFIX));
        if (!thresholdChanged) {
            return;
        }
        log.info("[sentinel] 检测到限流阈值配置变更，开始重新加载规则。变更的 key={}", event.getKeys());
        refreshRules();
    }

    /**
     * 从 {@link Environment} 现读最新阈值并重载规则。
     * <p>
     * ⚠️ 每次都必须重新 loadRules：Sentinel 的规则表是**全量替换**语义，
     * 不重新 load 的话旧规则会一直生效。
     */
    private void refreshRules() {
        double productQps = environment.getProperty(CONFIG_KEY_PREFIX + ".product-qps", Double.class, 100.0);
        double orderQps = environment.getProperty(CONFIG_KEY_PREFIX + ".order-qps", Double.class, 50.0);

        Set<GatewayFlowRule> rules = new HashSet<>();
        // setIntervalSec(1) + 统计粒度 1 秒，即「每秒最多 N 个请求」
        rules.add(new GatewayFlowRule("mall-product")
                .setGrade(RuleConstant.FLOW_GRADE_QPS)
                .setCount(productQps)
                .setIntervalSec(1));
        rules.add(new GatewayFlowRule("mall-order")
                .setGrade(RuleConstant.FLOW_GRADE_QPS)
                .setCount(orderQps)
                .setIntervalSec(1));
        GatewayRuleManager.loadRules(rules);

        // ★ 这行日志是"可观测锚点"：验证时搜它就知道规则有没有真的重载、用的什么阈值
        log.info("[sentinel] 网关流控规则已加载：mall-product={} QPS, mall-order={} QPS", productQps, orderQps);
    }
}
