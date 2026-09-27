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
        try {
            // 核心：调用Service方法，真正执行【取消超时订单】
            // 内部会做：取消订单 + 释放库存 + 退还优惠券/积分
            portalOrderService.cancelOrder(orderId);
            // 打印日志，记录处理了哪个订单
            LOGGER.info("process orderId:{}", orderId);
        } catch (Exception e) {
            // ★★ 这里必须把异常「吃掉」，不能再抛出去。
            //
            // 原因（踩过的坑）：RabbitMQ 的 ack 机制是「方法正常返回 = ack」，
            // 一旦抛异常，消息就**不会被确认**，Broker 会把它重新投递给消费者
            // → 消费 → 再抛异常 → 再重投 …… 变成**无限循环**。
            // 实测现象：日志疯狂刷同一个订单的异常栈（几秒内刷到 5 万多行），
            //          队列状态显示该消息一直停在 unacknowledged。
            //
            // 代价与取舍：
            //   吞掉异常 = 这条消息被 ack 丢弃 = 该订单**不会被自动取消**（库存不释放），
            //   需要人工介入或补偿任务。但相比「无限重投把服务刷死」，这个代价是值得的。
            //
            // 生产环境的完整做法（本项目暂未做，已记入待办）：
            //   ① 配死信队列（DLX）：失败消息进专门的队列，不影响主流程；
            //   ② 加「重试次数上限」（用消息头记录次数），超过才丢；
            //   ③ 失败订单落库，由定时任务补偿 —— 保证最终一致。
            LOGGER.error("[cancel-order] 取消订单失败，已丢弃该消息以避免 RabbitMQ 无限重投。orderId={}", orderId, e);
        }
    }
}
