package com.macro.mall.gateway.config;

import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayFlowRule;
import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayRuleManager;
import com.alibaba.csp.sentinel.slots.block.RuleConstant;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import java.util.HashSet;
import java.util.Set;

/**
 * Sentinel 网关流控规则配置。
 *
 * <h3>网关限流在整个防护体系里的位置</h3>
 * 它是**最外层的一道闸门**：请求还没进到任何业务服务，就先在这里被拦掉。
 * 好处是「脏流量根本不打到后端」—— 相比在业务服务里限流，网关限流更省资源。
 *
 * <pre>
 *   浏览器 → [网关：路由级限流] → [服务：接口级限流] → [服务间：Feign 熔断降级]
 *             ↑ 本类负责第一层
 * </pre>
 *
 * <h3>★ 与业务服务限流的关键区别：资源（resource）是什么</h3>
 * <ul>
 * <li>业务服务：资源 = **URL 或方法**（如 {@code /product/detail/26}）；</li>
 * <li>网关：资源 = **路由 id**（如 {@code mall-product}）。
 * 因为限流要发生在**转发之前**，此刻还不知道请求会被负载均衡打到哪个实例上，
 * 所以只能按「这条路由」这个粒度限。</li>
 * </ul>
 * 因此下面的 {@code "mall-product"} / {@code "mall-order"} 必须与 yml 里
 * {@code spring.cloud.gateway.server.webflux.routes[].id} **完全一致**，
 * 写错了不会报错，只是规则永远不生效 —— 又一个「静默失效」。
 *
 * <h3>规则的两种来源（本类只负责「兜底」那一半）</h3>
 * <ol>
 * <li><b>代码初始化（本类）</b>：启动时 load 一份默认规则。优点是纳入版本控制、
 * 重启不丢；缺点是改阈值要改代码（或改 yml 后重启）。</li>
 * <li><b>Dashboard 推送</b>：在控制台实时改，立即生效 —— 但**默认只存在客户端内存里，
 * 重启就丢**。生产环境要配合 Nacos 数据源做持久化，否则重启后退回本类的兜底值。</li>
 * </ol>
 * 两者叠加使用：本类保证「任何情况下都有一份可用的底线规则」，Dashboard 用于临时调整。
 *
 * <h3>API 细节（版本相关的坑）</h3>
 * {@code GatewayRuleManager.loadRules(...)} 接收 {@code Set} 而不是 {@code List}。
 *
 * <h3>限流响应体在哪配（不在本类）</h3>
 * 被限流时的响应由 <b>yml 的 {@code spring.cloud.sentinel.scg.fallback}</b> 配置
 * （见 application.yml），SCA 内置实现会正确写出 body。
 * <p>
 * ⚠️ 踩过的坑：最初用 Java 代码 {@code GatewayCallbackManager.setBlockHandler(...)}
 * 返回 {@code ServerResponse.body(...)}，HTTP 状态码 429 是对的、**但 body 是空的** ——
 * 因为 Sentinel 内部写响应时用的 {@code ServerResponse.Context} 未必注册了 JSON 编码器，
 * 对象既没被序列化也没报错。改用 SCA 的 yml 配置后 body 正常。
 */
@Configuration
public class SentinelGatewayConfig {

    private static final Logger log = LoggerFactory.getLogger(SentinelGatewayConfig.class);

    /** product 路由的 QPS 阈值（读多写少，给得宽一些） */
    @Value("${secure.sentinel.gateway.product-qps:100}")
    private double productQps;

    /** order 路由的 QPS 阈值（涉及下单/扣库存，给得紧一些） */
    @Value("${secure.sentinel.gateway.order-qps:50}")
    private double orderQps;

    @PostConstruct
    public void initFlowRules() {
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
        log.info("[sentinel] 网关流控规则已加载：mall-product={} QPS, mall-order={} QPS", productQps, orderQps);
    }
}
