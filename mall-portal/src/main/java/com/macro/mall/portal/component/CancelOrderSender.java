package com.macro.mall.portal.component;

import com.macro.mall.portal.domain.QueueEnum;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.AmqpTemplate;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 取消订单消息的发送者
 * Created by macro on 2018/9/14.
 */
@Component
public class CancelOrderSender {

    private static final Logger LOGGER = LoggerFactory.getLogger(CancelOrderSender.class);

    @Autowired
    private AmqpTemplate amqpTemplate; // RabbitMQ 模板

    public void sendMessage(Long orderId, final long delayTimes){
        // 给延迟队列发送消息
        amqpTemplate.convertAndSend(
                QueueEnum.QUEUE_TTL_ORDER_CANCEL.getExchange(), // 交换机
                QueueEnum.QUEUE_TTL_ORDER_CANCEL.getRouteKey(),  // 路由键
                orderId,                                         // 消息内容：订单ID
                new MessagePostProcessor() {
                    @Override
                    public Message postProcessMessage(Message message) {
                        // 给消息设置延迟时间（毫秒）
                        message.getMessageProperties().setExpiration(String.valueOf(delayTimes));
                        return message;
                    }
                }
        );
        LOGGER.info("send orderId:{}",orderId);
    }

}
