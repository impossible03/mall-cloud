package com.macro.mall.infrastructure.persistence.mybatis;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 领券扣减的**幂等日志**（消费端去重）。
 *
 * <p>为什么必须有它：上游用 Outbox 保证「消息不丢」，代价是**至少一次投递** ——
 * 同一条消息可能被投递两次（投递成功但标记状态前进程崩溃、定时任务与快速路径撞车）。
 * 而 {@code decreaseCount} 是「减一」这种**非幂等**操作，重放就会把券扣两次。
 *
 * <p>做法：用 {@code request_id} 主键当幂等键，先抢占、再扣减，两者在**同一个本地事务**里。
 */
public interface CouponReceiveLogDao {

    /**
     * 抢占幂等键。用 {@code INSERT IGNORE} 而不是「先查再插」：
     * 后者在并发下有窗口，且靠捕获唯一键异常来控制流程会污染 Spring 事务（标记 rollback-only）。
     *
     * @return 1=抢占成功（首次处理）；0=已存在（重复投递，直接返回上次结果）
     */
    @Insert("INSERT IGNORE INTO coupon_receive_log(request_id, coupon_id, create_time) "
            + "VALUES(#{requestId}, #{couponId}, NOW())")
    int tryInsert(@Param("requestId") String requestId, @Param("couponId") Long couponId);

    /** 上次的处理结果：1=扣减成功；0=当时券已领完 */
    @Select("SELECT result FROM coupon_receive_log WHERE request_id = #{requestId}")
    Integer selectResult(@Param("requestId") String requestId);

    @Update("UPDATE coupon_receive_log SET result = #{result} WHERE request_id = #{requestId}")
    int updateResult(@Param("requestId") String requestId, @Param("result") int result);
}
