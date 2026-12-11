package com.macro.mall.infrastructure.outbox.mapper;

import com.macro.mall.infrastructure.outbox.MqMessage;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Date;
import java.util.List;

/**
 * 本地消息表 Mapper（独立手写，不经过 MyBatis Generator —— 它不属于任何业务域表）。
 *
 * <p>
 * ★ **为什么单独放在 {@code .mapper} 子包，而不是直接放 {@code outbox} 包**：
 * {@code @MapperScan} 会把指定包下（含子包）的**所有接口**都注册成 Mapper。
 * outbox 包里还有 {@code OutboxHandler} 这个基础设施接口 —— 一旦被误注册，
 * 注入 {@code List<OutboxHandler>} 拿到的就是 MyBatis 代理对象，
 * 调用它的方法会抛 {@code Invalid bound statement (not found)}，
 * 而且报错点是「启动时创建 OutboxDispatcher」，看着跟 Mapper 毫无关系，极难定位。
 * 约定：**Mapper 一律放在 {@code .mapper} 子包里**。
 */
public interface MqMessageMapper {

    /** 登记一条「待投递」消息（在调用方的本地事务里执行） */
    @Insert("INSERT INTO mq_message (topic, biz_key, payload, status, retry_count, create_time, update_time) "
            + "VALUES (#{topic}, #{bizKey}, #{payload}, 0, 0, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(MqMessage message);

    @Select("SELECT * FROM mq_message WHERE id = #{id}")
    MqMessage selectById(@Param("id") Long id);

    /** 扫描「待投递且已到重试时间」的消息，供定时任务补偿 */
    @Select("SELECT * FROM mq_message WHERE status = 0 "
            + "AND (next_retry_time IS NULL OR next_retry_time <= NOW()) "
            + "ORDER BY id LIMIT #{limit}")
    List<MqMessage> selectPending(@Param("limit") int limit);

    /**
     * ★ 抢占投递权：把 status 由 0 改成 1。
     * 返回 1 的线程才去真正调用远程 —— 用一条**带条件的 UPDATE**（行锁 + CAS）
     * 保证同一条消息不会被并发/重复投递。
     */
    @Update("UPDATE mq_message SET status = 1, update_time = NOW() "
            + "WHERE id = #{id} AND status = 0 "
            + "AND (next_retry_time IS NULL OR next_retry_time <= NOW())")
    int tryLockForSending(@Param("id") Long id);

    @Update("UPDATE mq_message SET status = 2, error_msg = NULL, update_time = NOW() WHERE id = #{id}")
    int markDone(@Param("id") Long id);

    @Update("UPDATE mq_message SET status = 3, error_msg = #{reason}, update_time = NOW() WHERE id = #{id}")
    int markCanceled(@Param("id") Long id, @Param("reason") String reason);

    @Update("UPDATE mq_message SET status = 4, error_msg = #{reason}, update_time = NOW() WHERE id = #{id}")
    int markFailed(@Param("id") Long id, @Param("reason") String reason);

    /** 退回待投递并安排下一次重试时间（指数退避） */
    @Update("UPDATE mq_message SET status = 0, retry_count = retry_count + 1, "
            + "next_retry_time = #{nextRetryTime}, error_msg = #{reason}, update_time = NOW() "
            + "WHERE id = #{id}")
    int scheduleRetry(@Param("id") Long id,
            @Param("nextRetryTime") Date nextRetryTime,
            @Param("reason") String reason);
}
