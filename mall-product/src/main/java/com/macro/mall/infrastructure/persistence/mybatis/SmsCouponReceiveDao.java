package com.macro.mall.infrastructure.persistence.mybatis;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 优惠券领取计数的原子扣减（拆库后供 mall-order 通过内部接口调用）。
 *
 * <p>为什么要单独写 SQL 而不是用 MBG 的 {@code updateByPrimaryKey}：
 * 「领券」是并发场景，先查再改（read-modify-write）会超发；
 * 必须把「判断 + 扣减」压进一条原子 UPDATE —— {@code WHERE count > 0} 即乐观锁，
 * 扣减失败（返回 0 行）说明券已被抢完。
 */
public interface SmsCouponReceiveDao {
    /**
     * 券数量 -1、领取数 +1；券已领完时返回 0
     */
    @Update("UPDATE sms_coupon SET `count` = `count` - 1, receive_count = IFNULL(receive_count, 0) + 1 "
            + "WHERE id = #{couponId} AND `count` > 0")
    int decreaseCount(@Param("couponId") Long couponId);
}
