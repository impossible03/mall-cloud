package com.macro.mall.infrastructure.config;

import com.macro.mall.portal.domain.QueueEnum;
import org.springframework.amqp.core.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 消息队列相关配置
 * Created by macro on 2018/9/14.
 */
@Configuration
public class RabbitMqConfig {

    /**
     * 订单消息实际消费队列所绑定的交换机
     */
    @Bean
    DirectExchange orderDirect() {
        return ExchangeBuilder
                .directExchange(QueueEnum.QUEUE_ORDER_CANCEL.getExchange())
                .durable(true)
                .build();
    }

    /**
     * 订单延迟队列所绑定的交换机
     */
    @Bean
    DirectExchange orderTtlDirect() {
        return ExchangeBuilder
                .directExchange(QueueEnum.QUEUE_TTL_ORDER_CANCEL.getExchange())
                .durable(true)
                .build();
    }

    /**
     * 订单实际消费队列
     */
    @Bean
    public Queue orderQueue() {
        return new Queue(QueueEnum.QUEUE_ORDER_CANCEL.getName());
    }

    /**
     * 订单延迟队列（死信队列）
     */
    @Bean
    public Queue orderTtlQueue() {
        return QueueBuilder
                .durable(QueueEnum.QUEUE_TTL_ORDER_CANCEL.getName())
                .withArgument("x-dead-letter-exchange", QueueEnum.QUEUE_ORDER_CANCEL.getExchange())//到期后转发的交换机
                .withArgument("x-dead-letter-routing-key", QueueEnum.QUEUE_ORDER_CANCEL.getRouteKey())//到期后转发的路由键
                .build();
    }

    /**
     * 将订单队列绑定到交换机
     */
    @Bean
    Binding orderBinding(DirectExchange orderDirect,Queue orderQueue){
        return BindingBuilder
                .bind(orderQueue)
                .to(orderDirect)
                .with(QueueEnum.QUEUE_ORDER_CANCEL.getRouteKey());
    }

    /**
     * 将订单延迟队列绑定到交换机
     */
    @Bean
    Binding orderTtlBinding(DirectExchange orderTtlDirect,Queue orderTtlQueue){
        return BindingBuilder
                .bind(orderTtlQueue)
                .to(orderTtlDirect)
                .with(QueueEnum.QUEUE_TTL_ORDER_CANCEL.getRouteKey());
    }

    // ==================== ★ 容错：重试队列 + 死信队列 ====================

    /**
     * 重试队列所绑定的交换机
     */
    @Bean
    DirectExchange orderRetryDirect() {
        return ExchangeBuilder
                .directExchange(QueueEnum.QUEUE_ORDER_CANCEL_RETRY.getExchange())
                .durable(true)
                .build();
    }

    /**
     * 死信（失败）队列所绑定的交换机
     */
    @Bean
    DirectExchange orderFailedDirect() {
        return ExchangeBuilder
                .directExchange(QueueEnum.QUEUE_ORDER_CANCEL_FAILED.getExchange())
                .durable(true)
                .build();
    }

    /**
     * ★ 重试队列：**延迟重试**的关键 —— 消费失败的消息搬到这里，
     * TTL（x-message-ttl）到期后由死信机制退回到**主交换机 + 主路由键**，
     * 也就是「隔一段时间再消费一次」。
     */
    @Bean
    public Queue orderRetryQueue() {
        return QueueBuilder
                .durable(QueueEnum.QUEUE_ORDER_CANCEL_RETRY.getName())
                // 重试间隔 —— 开发环境用 10 秒便于观察；生产建议改成更长的退避时间（或者用多级队列做指数退避）
                .withArgument("x-message-ttl", 10000)
                // 到期后回到主队列（注意：是「主交换机 + 主路由键」，不是重试自己）
                .withArgument("x-dead-letter-exchange", QueueEnum.QUEUE_ORDER_CANCEL.getExchange())
                .withArgument("x-dead-letter-routing-key", QueueEnum.QUEUE_ORDER_CANCEL.getRouteKey())
                .build();
    }

    /**
     * ★ 死信（失败）队列：不设 TTL，消息长期保留
     */
    @Bean
    public Queue orderFailedQueue() {
        return QueueBuilder
                .durable(QueueEnum.QUEUE_ORDER_CANCEL_FAILED.getName())
                .build();
    }

    @Bean
    Binding orderRetryBinding(DirectExchange orderRetryDirect, Queue orderRetryQueue) {
        return BindingBuilder
                .bind(orderRetryQueue)
                .to(orderRetryDirect)
                .with(QueueEnum.QUEUE_ORDER_CANCEL_RETRY.getRouteKey());
    }

    @Bean
    Binding orderFailedBinding(DirectExchange orderFailedDirect, Queue orderFailedQueue) {
        return BindingBuilder
                .bind(orderFailedQueue)
                .to(orderFailedDirect)
                .with(QueueEnum.QUEUE_ORDER_CANCEL_FAILED.getRouteKey());
    }

}
