package com.macro.mall.portal.component;

import com.macro.mall.portal.service.OmsPortalOrderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 取消订单消息的接收者
 * Created by macro on 2018/9/14.
 */
@Component
// 监听 RabbitMQ 队列：mall.order.cancel（真正处理取消订单的队列）
@RabbitListener(queues = "mall.order.cancel")
public class CancelOrderReceiver {
    private static final Logger LOGGER = LoggerFactory.getLogger(CancelOrderReceiver.class);

    // 注入订单Service，用来执行取消订单
    @Autowired
    private OmsPortalOrderService portalOrderService;

    /**
     * 接收延迟队列发来的订单ID，处理订单取消
     *
     * @param orderId 超时未支付的订单ID
     */
    @RabbitHandler  // MQ消息处理方法
    public void handle(Long orderId) {
        // 核心：调用Service方法，真正执行【取消超时订单】
        // 内部会做：取消订单 + 释放库存 + 退还优惠券/积分
        portalOrderService.cancelOrder(orderId);

        // 打印日志，记录处理了哪个订单
        LOGGER.info("process orderId:{}", orderId);
    }
}
