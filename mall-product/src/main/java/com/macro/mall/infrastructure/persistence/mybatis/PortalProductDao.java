package com.macro.mall.infrastructure.persistence.mybatis;

import com.macro.mall.model.SmsCoupon;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 前台商品相关自定义Dao
 * Created by macro on 2018/8/2.
 *
 * <p>★ 拆库后的收敛：只剩 {@link #getAvailableCouponList}（只查商品库的 sms_coupon 系列表）。
 * 原来的 {@code getCartProduct / getPromotionProductList} 都 JOIN 了 {@code pms_sku_stock}
 * （订单库），已随购物车 / 促销算价一起迁到 mall-order ——
 * **SQL 跟着它依赖的表走，才能保证永远不跨库**。
 */
public interface PortalProductDao {
    /**
     * 获取可用优惠券列表
     */
    List<SmsCoupon> getAvailableCouponList(@Param("productId") Long productId, @Param("productCategoryId") Long productCategoryId);
}
