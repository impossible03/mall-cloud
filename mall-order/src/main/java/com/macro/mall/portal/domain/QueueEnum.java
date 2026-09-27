package com.macro.mall.portal.domain;

import lombok.Getter;

/**
 * 消息队列枚举类
 * Created by macro on 2018/9/14.
 */
@Getter
public enum QueueEnum {
    /**
     * 消息通知队列
     */
    QUEUE_ORDER_CANCEL("mall.order.direct", "mall.order.cancel", "mall.order.cancel"),
    /**
     * 消息通知ttl队列
     */
    QUEUE_TTL_ORDER_CANCEL("mall.order.direct.ttl", "mall.order.cancel.ttl", "mall.order.cancel.ttl"),
    /**
     * ★ 重试队列（延迟重试）：消费失败的消息先搬到这，**TTL 到期后由死信机制退回主队列**再消费一次。
     *   队列声明里的 x-message-ttl 就是「重试间隔」（见 RabbitMqConfig）。
     */
    QUEUE_ORDER_CANCEL_RETRY("mall.order.direct.retry", "mall.order.cancel.retry", "mall.order.cancel.retry"),
    /**
     * ★ 死信队列：重试次数用完仍然失败的消息落到这里，**保留现场**供人工排查 / 后续补偿。
     *   刻意不设 TTL、也不配死信 —— 消息会一直留着，不会自己消失。
     */
    QUEUE_ORDER_CANCEL_FAILED("mall.order.direct.failed", "mall.order.cancel.failed", "mall.order.cancel.failed");

    /**
     * 交换名称
     */
    private final String exchange;
    /**
     * 队列名称
     */
    private final String name;
    /**
     * 路由键
     */
    private final String routeKey;

    QueueEnum(String exchange, String name, String routeKey) {
        this.exchange = exchange;
        this.name = name;
        this.routeKey = routeKey;
    }
}
