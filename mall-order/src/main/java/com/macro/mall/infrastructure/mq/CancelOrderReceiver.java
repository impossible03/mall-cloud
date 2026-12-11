package com.macro.mall.infrastructure.mq;

import com.macro.mall.portal.domain.QueueEnum;
import com.macro.mall.portal.service.OmsPortalOrderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.AmqpTemplate;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.ObjectInputStream;
import java.nio.charset.StandardCharsets;

/**
 * 取消订单消息的接收者 —— ★ 带「退避重试 + 死信」的完整容错版。
 *
 * <h3>消息是怎么流转的</h3>
 * 
 * <pre>
 *   下单 ──► TTL 队列(mall.order.cancel.ttl，15 分钟)
 *              │ 到期，由 x-dead-letter 转发
 *              ▼
 *          主队列(mall.order.cancel) ──► 本类消费
 *              │
 *              ├─ 成功 ─────────────────► ack，结束
 *              └─ 失败
 *                   ├─ 未到上限 ───────► 重试队列(mall.order.cancel.retry，TTL 10s)
 *                   │                      │ 到期，由 x-dead-letter 退回**主交换机**
 *                   │                      └──► 回到主队列，再消费一次（最多 3 轮）
 *                   └─ 到上限 ─────────► 死信队列(mall.order.cancel.failed)，保留现场
 * </pre>
 *
 * <h3>★ 两个必须守住的原则</h3>
 * <ol>
 * <li><b>异常绝对不能逃出监听方法</b>：方法正常返回 = ack；抛异常 = 消息不被确认 →
 * Broker 会一直重投，把服务刷死（见实施日志·教训二十八）。所以这里 catch 住一切。</li>
 * <li><b>失败 ≠ 丢弃</b>：与上一版「catch 住然后扔掉」的止血方案的区别是 ——
 * 失败消息会被**搬到**重试队列或死信队列，不会凭空消失。</li>
 * </ol>
 *
 * <h3>★ 为什么这里可以重试（幂等性依据）</h3>
 * {@code cancelOrder} 的前置条件是「订单存在 且 status=0 且未删除」，否则直接返回 ——
 * 也就是说**重复投递是安全的**（已取消 / 已支付的订单不会被再次取消）。
 * 反过来：如果业务不幂等，就绝不能这样简单重试，必须先做去重。
 *
 * <h3>为什么收原始 {@link Message}，而不是直接收 Long</h3>
 * 若写成 {@code handle(Long orderId)}，消息体解析失败会发生在**容器层**（还没进方法体），
 * 本类的 try/catch 根本兜不住 —— 那种「毒消息」会绕过重试与死信逻辑，可能无限重投。
 * 收原始 Message 自己解析，才能保证**任何失败**都走同一套容错。
 */
@Component
public class CancelOrderReceiver {

    private static final Logger LOGGER = LoggerFactory.getLogger(CancelOrderReceiver.class);

    /** 重试次数上限（达到后进死信队列，不再自动重试） */
    private static final int MAX_RETRY = 3;

    /** 自定义消息头：记录已重试次数 */
    private static final String HEADER_RETRY_COUNT = "x-retry-count";

    @Autowired
    private OmsPortalOrderService portalOrderService;

    @Autowired
    private AmqpTemplate amqpTemplate;

    /**
     * 监听主队列（名称对应 {@link QueueEnum#QUEUE_ORDER_CANCEL}，注解里只能用字面量）
     */
    @RabbitListener(queues = "mall.order.cancel")
    public void handle(Message message) {
        int retryCount = getRetryCount(message);
        Long orderId = null;
        try {
            orderId = extractOrderId(message);
            // 真正执行取消订单（内部幂等：不满足「status=0 且未删除」会直接返回）
            portalOrderService.cancelOrder(orderId);
            LOGGER.info("[cancel-order] 处理成功 orderId={}（第 {} 次尝试）", orderId, retryCount + 1);
        } catch (Exception e) {
            LOGGER.error("[cancel-order] 处理失败 orderId={}，已重试 {}/{} 次", orderId, retryCount, MAX_RETRY, e);
            if (retryCount < MAX_RETRY) {
                // ① 未到上限 → 搬进重试队列；TTL 到期后会自动回到主队列再消费一次
                republish(QueueEnum.QUEUE_ORDER_CANCEL_RETRY, message, retryCount + 1);
            } else {
                // ② 到上限 → 进死信队列保留现场，不再自动重试。
                // 该订单最终由 OrderTimeOutCancelTask（每 10 分钟扫「超时未付款」订单）补偿，保证最终一致。
                republish(QueueEnum.QUEUE_ORDER_CANCEL_FAILED, message, retryCount);
            }
        }
        // ★ 方法正常返回 = ack。不要在这里 throw —— 原因见类注释「原则 1」。
    }

    /**
     * 把消息**原样**搬到目标队列，并在消息头里记下已重试次数。
     * <p>
     * 刻意保留原始消息体（不反序列化再序列化），这样死信队列里的消息与原始消息**字节一致**，便于排查。
     */
    private void republish(QueueEnum target, Message original, int retryCount) {
        try {
            Message copy = MessageBuilder
                    .withBody(original.getBody())
                    .setContentType(original.getMessageProperties().getContentType())
                    .setHeader(HEADER_RETRY_COUNT, retryCount)
                    .build();
            amqpTemplate.send(target.getExchange(), target.getRouteKey(), copy);
            LOGGER.warn("[cancel-order] 消息已转入 {}（retryCount={}）", target.getName(), retryCount);
        } catch (Exception ex) {
            // 连「搬运失败消息」都失败（例如 Broker 不可用）：只能落日志，靠人工介入
            LOGGER.error("[cancel-order] 消息搬运失败，该消息将丢失！target={} retryCount={}",
                    target.getName(), retryCount, ex);
        }
    }

    /**
     * 从消息体解析订单 ID。
     * <p>
     * ① 业务发送端用 SimpleMessageConverter 把 Long 序列化成 Java 序列化字节流；
     * ② 运维用管理控制台手工投递时可能是纯文本。
     * 两种都支持，其它情况一律抛异常 —— 从而走「重试 → 死信」这套容错。
     */
    private Long extractOrderId(Message message) throws Exception {
        byte[] body = message.getBody();
        // Java 序列化流以 0xACED 开头
        if (body.length >= 2 && body[0] == (byte) 0xAC && body[1] == (byte) 0xED) {
            try (ObjectInputStream ois = new ObjectInputStream(new ByteArrayInputStream(body))) {
                Object obj = ois.readObject();
                if (obj instanceof Number number) {
                    return number.longValue();
                }
                throw new IllegalArgumentException("消息体不是订单ID：" + obj);
            }
        }
        return Long.valueOf(new String(body, StandardCharsets.UTF_8).trim());
    }

    private int getRetryCount(Message message) {
        Object value = message.getMessageProperties().getHeader(HEADER_RETRY_COUNT);
        if (value == null) {
            return 0;
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
