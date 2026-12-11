package com.macro.mall.admin.service;

import com.macro.mall.model.SmsCouponHistory;

import java.util.List;

/**
 * 优惠券领取记录管理Service
 * Created by macro on 2018/11/6.
 *
 * <p>★ 从 mall-product 迁到 mall-order：{@code sms_coupon_history} 归订单库
 * （会员领券记录，与下单核销处于同一事务边界），归属服务必须跟着表走。
 */
public interface SmsCouponHistoryService {
    /**
     * 分页查询优惠券领取记录
     * @param couponId 优惠券id
     * @param useStatus 使用状态
     * @param orderSn 使用订单号码
     */
    List<SmsCouponHistory> list(Long couponId, Integer useStatus, String orderSn, Integer pageSize, Integer pageNum);
}
