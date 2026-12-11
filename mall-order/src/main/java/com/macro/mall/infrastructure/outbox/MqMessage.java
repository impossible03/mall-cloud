package com.macro.mall.infrastructure.outbox;

import lombok.Data;

import java.util.Date;

/**
 * 本地消息表（Outbox）实体。
 *
 * <p>它记录的是「一件**必须**在别的服务里完成的事」——
 * 例如「把商品库的券数量扣 1」。本地事务只负责把这条记录和业务数据一起写进本库，
 * 真正调用远程由 {@link OutboxDispatcher} 异步完成，因此本地事务不会因为远程 failure 而丢消息。
 *
 * <p>{@link #id} 有双重身份：消息主键 + 跨服务调用的**幂等键**（消费端按它去重）。
 */
@Data
public class MqMessage {

    /** 待投递 */
    public static final int STATUS_PENDING = 0;
    /** 投递中（已被某个线程抢占，防止并发重复投递） */
    public static final int STATUS_SENDING = 1;
    /** 已完成 */
    public static final int STATUS_DONE = 2;
    /** 已取消：业务上明确失败（如券已领完），本地状态已补偿 */
    public static final int STATUS_CANCELED = 3;
    /** 投递失败：超过重试上限，停止自动重试，等人工介入（消息仍在库里，不会丢） */
    public static final int STATUS_FAILED = 4;

    private Long id;
    private String topic;
    private String bizKey;
    private String payload;
    private Integer status;
    private Integer retryCount;
    private Date nextRetryTime;
    private String errorMsg;
    private Date createTime;
    private Date updateTime;
}
