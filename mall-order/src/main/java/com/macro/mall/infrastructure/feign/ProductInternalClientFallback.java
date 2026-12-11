package com.macro.mall.infrastructure.feign;

import com.macro.mall.model.PmsBrand;
import com.macro.mall.model.PmsProduct;
import com.macro.mall.model.PmsProductAttribute;
import com.macro.mall.model.PmsProductFullReduction;
import com.macro.mall.model.PmsProductLadder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

/**
 * {@link ProductInternalClient} 的降级工厂。
 *
 * <h3>为什么用 FallbackFactory 而不是 fallback</h3>
 * {@code fallback} 只给一个兜底实现，拿不到「为什么失败」；
 * {@code FallbackFactory} 能拿到 {@code Throwable}，可以区分**超时 / 连接拒绝 / 业务异常**，
 * 也方便把原因写进日志（下面每个方法都打了 warn + cause）。
 *
 * <h3>★ 降级的核心设计原则：读操作返回空，写操作必须抛异常</h3>
 * <table border="1">
 *   <tr><th>操作类型</th><th>降级策略</th><th>理由</th></tr>
 *   <tr>
 *     <td>**读**（查商品/属性/促销/品牌）</td>
 *     <td>返回**空集合**</td>
 *     <td>可用性优先：购物车里少显示一个商品的促销信息，远好过整个页面 500。
 *         用户感知是「这个商品的优惠暂时没显示」，而不是「网站坏了」。</td>
 *   </tr>
 *   <tr>
 *     <td>**写**</td>
 *     <td>**抛异常**（不吞掉）</td>
 *     <td>绝不能返回「成功」的假象 —— 那会让调用方继续按"写成功了"往下走，
 *         产生数据不一致。宁可失败得明显，也不要"静默地少写一条数据"。</td>
 *   </tr>
 * </table>
 * 本接口全部是读操作，所以全部返回空集合。
 * （写操作的例子见 {@code OrderSkuClientFallback}）
 *
 * <p>⚠️ 注意返回 {@code Collections.emptyList()} 而不是 {@code null}：
 * 调用方普遍会直接遍历返回值（如 {@code list.stream()}），返回 null 会 NPE ——
 * 那降级就从「保护系统」变成了「换个地方炸」。
 */
@Component
public class ProductInternalClientFallback implements FallbackFactory<ProductInternalClient> {

    private static final Logger log = LoggerFactory.getLogger(ProductInternalClientFallback.class);

    @Override
    public ProductInternalClient create(Throwable cause) {
        return new ProductInternalClient() {
            @Override
            public List<PmsProduct> listByIds(List<Long> ids) {
                log.warn("[feign-fallback] mall-product 不可用，listByIds 降级返回空集合, ids={}", ids, cause);
                return Collections.emptyList();
            }

            @Override
            public List<PmsProductAttribute> listAttributeByCategoryIds(List<Long> categoryIds) {
                log.warn("[feign-fallback] mall-product 不可用，listAttributeByCategoryIds 降级返回空集合, categoryIds={}",
                        categoryIds, cause);
                return Collections.emptyList();
            }

            @Override
            public List<PmsProductLadder> listLadderByProductIds(List<Long> productIds) {
                log.warn("[feign-fallback] mall-product 不可用，listLadderByProductIds 降级返回空集合, productIds={}",
                        productIds, cause);
                return Collections.emptyList();
            }

            @Override
            public List<PmsProductFullReduction> listFullReductionByProductIds(List<Long> productIds) {
                log.warn("[feign-fallback] mall-product 不可用，listFullReductionByProductIds 降级返回空集合, productIds={}",
                        productIds, cause);
                return Collections.emptyList();
            }

            @Override
            public List<PmsBrand> brandListByIds(List<Long> ids) {
                log.warn("[feign-fallback] mall-product 不可用，brandListByIds 降级返回空集合, ids={}", ids, cause);
                return Collections.emptyList();
            }
        };
    }
}
