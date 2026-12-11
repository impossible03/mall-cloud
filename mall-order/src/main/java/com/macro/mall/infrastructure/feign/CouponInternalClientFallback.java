package com.macro.mall.infrastructure.feign;

import com.macro.mall.common.exception.Asserts;
import com.macro.mall.model.SmsCoupon;
import com.macro.mall.model.SmsCouponProductCategoryRelation;
import com.macro.mall.model.SmsCouponProductRelation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

/**
 * {@link CouponInternalClient} 的降级工厂。
 *
 * <h3>★ 这个类最能说明「读写降级策略必须不同」</h3>
 * 同一个 Feign 接口里，两类方法的降级行为**刻意做成相反**：
 *
 * <table border="1">
 * <tr>
 * <th>方法</th>
 * <th>类型</th>
 * <th>降级行为</th>
 * </tr>
 * <tr>
 * <td>{@code listByIds} / {@code listByProduct} / 两个查关联</td>
 * <td>读</td>
 * <td>返回空集合（"这个用户暂时查不到优惠券"）</td>
 * </tr>
 * <tr>
 * <td>{@code decreaseCount}（领券时扣券数量）</td>
 * <td>**写**</td>
 * <td>**抛异常**</td>
 * </tr>
 * </table>
 *
 * <p>
 * <b>为什么 {@code decreaseCount} 绝不能"降级返回 0 或 1"</b>：
 * 
 * <pre>
 *   wishful thinking：返回 1 假装扣减成功
 *     → 用户在 order 侧拿到了券（本地写了 sms_coupon_history）
 *     → 但 product 侧的券库存根本没减
 *     → 结果：券被超发，「券的剩余数量」这个数据永久错乱
 *
 *   返回 0（当作"已领完"）
 *     → 用户看到"券已领完"，但其实是服务故障，不是真的领完
 *     → 属于「用错误的业务语义掩盖技术故障」，排查时会被误导
 * </pre>
 * 
 * 正确做法就是**让异常往上抛**：现在的调用方是 Outbox 投递器（{@code OutboxDispatcher}），
 * 它会捕获异常并转为「指数退避重试」；消息不丢，等服务恢复后自动补上。
 * （改造前这里是同步调用，抛异常靠 {@code add} 上的 {@code @Transactional} 回滚本地 ——
 * 那种写法覆盖不了「远程已扣成功、本地却回滚」的窗口，因此换成了 Outbox。）
 *
 * <h3>关于抛出的是什么异常</h3>
 * 这里用 {@code Asserts.fail} 抛 mall 的业务异常（{@code ApiException}），
 * 会被全局异常处理器转成带 message 的 {@code CommonResult}，
 * 前端能直接展示这句话，而不是一个裸的 500。
 */
@Component
public class CouponInternalClientFallback implements FallbackFactory<CouponInternalClient> {

    private static final Logger log = LoggerFactory.getLogger(CouponInternalClientFallback.class);

    @Override
    public CouponInternalClient create(Throwable cause) {
        return new CouponInternalClient() {
            @Override
            public List<SmsCoupon> listByIds(List<Long> ids) {
                log.warn("[feign-fallback] mall-product 不可用，coupon.listByIds 降级返回空集合, ids={}", ids, cause);
                return Collections.emptyList();
            }

            @Override
            public List<SmsCouponProductRelation> listProductRelationByCouponIds(List<Long> couponIds) {
                log.warn("[feign-fallback] mall-product 不可用，listProductRelationByCouponIds 降级返回空集合, couponIds={}",
                        couponIds, cause);
                return Collections.emptyList();
            }

            @Override
            public List<SmsCouponProductCategoryRelation> listCategoryRelationByCouponIds(List<Long> couponIds) {
                log.warn("[feign-fallback] mall-product 不可用，listCategoryRelationByCouponIds 降级返回空集合, couponIds={}",
                        couponIds, cause);
                return Collections.emptyList();
            }

            /**
             * ★ 写操作：绝不降级，直接抛异常 —— 由 Outbox 投递器捕获并安排重试
             */
            @Override
            public Integer decreaseCount(Long couponId, String requestId) {
                log.error("[feign-fallback] mall-product 不可用，领券扣减失败（不降级，转由 Outbox 重试）"
                        + "couponId={} requestId={}", couponId, requestId, cause);
                Asserts.fail("优惠券服务暂时不可用，请稍后重试");
                return null;
            }

            @Override
            public List<SmsCoupon> listByProduct(Long productId) {
                log.warn("[feign-fallback] mall-product 不可用，coupon.listByProduct 降级返回空集合, productId={}",
                        productId, cause);
                return Collections.emptyList();
            }
        };
    }
}
