package com.macro.mall.order.feign;

import com.macro.mall.model.SmsCoupon;
import com.macro.mall.model.SmsCouponProductCategoryRelation;
import com.macro.mall.model.SmsCouponProductRelation;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * 优惠券模板域内部接口客户端（券模板在商品库，领券记录在本服务）。
 *
 * <p>
 * <p>
 * 归属划分见 {@code CouponInternalController} 注释：
 * 模板随商品域、领券记录随会员域；领券时的计数扣减走
 * {@link #decreaseCount(Long, String)}（商品库侧的一条原子 UPDATE）。
 *
 * <p>
 * ★ {@code fallbackFactory}：读操作降级返回空集合，但 {@code decreaseCount}
 * 是**写**操作 → 降级时抛异常让本地事务回滚（详见 {@link CouponInternalClientFallback}）。
 */
@FeignClient(name = "mall-product", path = "/internal/coupon", contextId = "couponInternalClient", fallbackFactory = CouponInternalClientFallback.class)
public interface CouponInternalClient {
    /**
     * 按 id 批量取券模板
     */
    @PostMapping("/listByIds")
    List<SmsCoupon> listByIds(@RequestBody List<Long> ids);

    /**
     * 按券 id 批量取「指定商品」关联
     */
    @PostMapping("/listProductRelationByCouponIds")
    List<SmsCouponProductRelation> listProductRelationByCouponIds(@RequestBody List<Long> couponIds);

    /**
     * 按券 id 批量取「指定分类」关联
     */
    @PostMapping("/listCategoryRelationByCouponIds")
    List<SmsCouponProductCategoryRelation> listCategoryRelationByCouponIds(@RequestBody List<Long> couponIds);

    /**
     * 原子扣减券数量；返回 0 表示券已领完。
     *
     * @param requestId 幂等键（取上游 Outbox 的消息 ID）。商品服务按它去重，
     *                  保证 Outbox 的「至少一次投递」不会变成「重复扣减」。
     */
    @PostMapping("/decreaseCount")
    Integer decreaseCount(@RequestParam("couponId") Long couponId, @RequestParam("requestId") String requestId);

    /**
     * 获取某商品可领取的优惠券（实现整体在商品服务侧）
     */
    @PostMapping("/listByProduct")
    List<SmsCoupon> listByProduct(@RequestParam("productId") Long productId);
}
