package com.macro.mall.infrastructure.feign;

import com.macro.mall.common.exception.Asserts;
import com.macro.mall.model.PmsSkuStock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

/**
 * {@link OrderSkuClient} 的降级工厂。
 *
 * <h3>读写降级策略不同（与 CouponInternalClientFallback 同一原则）</h3>
 * <table border="1">
 *   <tr><th>方法</th><th>类型</th><th>降级行为</th></tr>
 *   <tr><td>{@code listByProductId}</td><td>读</td><td>返回空集合</td></tr>
 *   <tr><td>{@code batchInsert} / {@code batchUpdate} / {@code batchDelete} / {@code deleteByProductId}</td>
 *       <td>**写**</td><td>**抛异常**</td></tr>
 * </table>
 *
 * <p><b>为什么这里的写操作尤其不能降级</b>：
 * <pre>
 *   后台「保存商品」时，商品本身写在商品库、sku 写在订单库（拆库后的必然结果）。
 *   如果 sku 写失败却被静默降级：
 *     → 商品表里有了这个商品
 *     → 但 sku 表里没有它的任何规格
 *     → 前台打开详情页看不到可选的规格，无法下单
 *   这是一个**数据不一致**，事后要靠人工比对才能发现 —— 比直接报错糟糕得多。
 * </pre>
 * 抛异常会让「保存商品」整体失败（该方法有 {@code @Transactional}），
 * 用户看到"库存服务暂不可用，请稍后重试"，数据保持干净。
 */
@Component
public class OrderSkuClientFallback implements FallbackFactory<OrderSkuClient> {

    private static final Logger log = LoggerFactory.getLogger(OrderSkuClientFallback.class);

    @Override
    public OrderSkuClient create(Throwable cause) {
        return new OrderSkuClient() {
            /**
             * 读操作：降级返回空集合（商品编辑回显时 sku 列表为空，总比报错好）
             */
            @Override
            public List<PmsSkuStock> listByProductId(Long productId) {
                log.warn("[feign-fallback] mall-order 不可用，listByProductId 降级返回空集合, productId={}",
                        productId, cause);
                return Collections.emptyList();
            }

            /** ★ 写操作：不降级，直接失败 */
            @Override
            public Integer batchInsert(List<PmsSkuStock> skuList) {
                log.error("[feign-fallback] mall-order 不可用，批量新增 sku 失败（不降级）", cause);
                Asserts.fail("库存服务暂时不可用，请稍后重试");
                return null;
            }

            /** ★ 写操作：不降级，直接失败 */
            @Override
            public Integer batchUpdate(List<PmsSkuStock> skuList) {
                log.error("[feign-fallback] mall-order 不可用，批量更新 sku 失败（不降级）", cause);
                Asserts.fail("库存服务暂时不可用，请稍后重试");
                return null;
            }

            /** ★ 写操作：不降级，直接失败 */
            @Override
            public Integer batchDelete(List<Long> ids) {
                log.error("[feign-fallback] mall-order 不可用，批量删除 sku 失败（不降级）ids={}", ids, cause);
                Asserts.fail("库存服务暂时不可用，请稍后重试");
                return null;
            }

            /** ★ 写操作：不降级，直接失败 */
            @Override
            public Integer deleteByProductId(Long productId) {
                log.error("[feign-fallback] mall-order 不可用，删除商品 sku 失败（不降级）productId={}", productId, cause);
                Asserts.fail("库存服务暂时不可用，请稍后重试");
                return null;
            }
        };
    }
}
