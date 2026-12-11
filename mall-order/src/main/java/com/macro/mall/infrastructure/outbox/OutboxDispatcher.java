package com.macro.mall.infrastructure.outbox;

import com.macro.mall.infrastructure.outbox.mapper.MqMessageMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Outbox 投递状态机：负责「抢占 → 调远程 → 按结果落状态」，是整套机制的核心。
 *
 * <p>只依赖 {@link MqMessageMapper} + 一组 {@link OutboxHandler}，不含任何业务逻辑。
 *
 * <h3>三种结果对应三种落库</h3>
 * <table border="1">
 *   <tr><th>结果</th><th>含义</th><th>落库</th></tr>
 *   <tr><td>deliver 返回 true</td><td>成功</td><td>status=2（已完成）</td></tr>
 *   <tr><td>deliver 返回 false</td><td>业务明确失败（重试无意义）</td><td>status=3（已取消）+ <b>补偿本地</b></td></tr>
 *   <tr><td>deliver 抛异常</td><td>技术性失败（可恢复）</td><td>指数退避重试；超上限 → status=4（待人工）</td></tr>
 * </table>
 *
 * <p>★ 关键取舍：**技术性失败绝不补偿**。服务只是暂时不可用就删掉用户领到的券，
 * 是比不一致更糟的事故。所以「超上限」只停自动重试并告警，消息留在库里等人工处理。
 */
@Service
public class OutboxDispatcher {

    private static final Logger LOGGER = LoggerFactory.getLogger(OutboxDispatcher.class);

    /** 最大重试次数，超过则停止自动重试 */
    private static final int MAX_RETRY = 5;

    private final MqMessageMapper messageMapper;
    private final Map<String, OutboxHandler> handlerMap;

    public OutboxDispatcher(MqMessageMapper messageMapper, List<OutboxHandler> handlers) {
        this.messageMapper = messageMapper;
        this.handlerMap = handlers.stream()
                .collect(Collectors.toMap(OutboxHandler::topic, Function.identity()));
    }

    public void dispatch(Long messageId) {
        MqMessage message = messageMapper.selectById(messageId);
        if (message == null || message.getStatus() != MqMessage.STATUS_PENDING) {
            return; // 不存在，或已被其它线程投递过
        }
        // 抢占：多个线程同时扫到同一条消息时，只有一个能把 0 改成 1
        if (messageMapper.tryLockForSending(messageId) == 0) {
            return;
        }
        OutboxHandler handler = handlerMap.get(message.getTopic());
        if (handler == null) {
            messageMapper.markCanceled(messageId, "没有对应的 OutboxHandler: " + message.getTopic());
            LOGGER.error("[outbox] 未找到处理器，消息已取消 id={} topic={}", messageId, message.getTopic());
            return;
        }
        try {
            if (handler.deliver(message)) {
                messageMapper.markDone(messageId);
                LOGGER.info("[outbox] 投递成功 id={} topic={}", messageId, message.getTopic());
            } else {
                messageMapper.markCanceled(messageId, "业务处理失败，已补偿本地");
                handler.compensate(message);
                LOGGER.warn("[outbox] 业务失败并已补偿本地 id={} topic={}", messageId, message.getTopic());
            }
        } catch (Exception e) {
            int tried = message.getRetryCount() + 1;
            if (tried >= MAX_RETRY) {
                // 只停止自动重试，不补偿 —— 消息仍在库里，可人工/后续补偿
                messageMapper.markFailed(messageId, "重试 " + tried + " 次仍失败: " + e.getMessage());
                LOGGER.error("[outbox] 重试 {} 次仍失败，转人工处理 id={} topic={}", tried, messageId,
                        message.getTopic(), e);
            } else {
                messageMapper.scheduleRetry(messageId, nextRetryTime(tried), e.getMessage());
                LOGGER.warn("[outbox] 投递失败，安排第 {} 次重试 id={}", tried, messageId, e);
            }
        }
    }

    /** 指数退避：10s、20s、40s、80s…（上限 5 分钟） */
    private Date nextRetryTime(int tried) {
        long delayMillis = Math.min(10_000L << (tried - 1), 300_000L);
        return new Date(System.currentTimeMillis() + delayMillis);
    }
}
