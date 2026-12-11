package com.macro.mall.infrastructure.outbox;

import com.macro.mall.infrastructure.outbox.mapper.MqMessageMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Outbox 定时补偿任务 —— 可靠性的**兜底路径**。
 *
 * <p>快速路径（事务提交后异步投递）会出现「消息没发出去」的情况：
 * 服务在提交后立刻宕机、线程池被拒、远程调用超时……这些都不会有人再管。
 * 本任务每 5 秒扫一次「待投递且已到重试时间」的消息，把它们捡起来重投 ——
 * 这就是「**至少一次投递**」的保证来源。重复投递的风险由消费端幂等（requestId 去重）兜住。
 *
 * <p>注：定时任务生效依赖 {@code SpringTaskConfig} 上的 {@code @EnableScheduling}。
 */
@Component
public class OutboxRetryTask {

    private static final Logger LOGGER = LoggerFactory.getLogger(OutboxRetryTask.class);

    /** 每轮最多处理多少条，避免一次扫太多把线程池打满 */
    private static final int BATCH_SIZE = 100;

    private final MqMessageMapper messageMapper;
    private final OutboxDispatcher dispatcher;

    public OutboxRetryTask(MqMessageMapper messageMapper, OutboxDispatcher dispatcher) {
        this.messageMapper = messageMapper;
        this.dispatcher = dispatcher;
    }

    @Scheduled(fixedDelay = 5000)
    public void compensate() {
        List<MqMessage> pendingList = messageMapper.selectPending(BATCH_SIZE);
        if (pendingList.isEmpty()) {
            return;
        }
        LOGGER.info("[outbox] 定时补偿：扫描到 {} 条待投递消息", pendingList.size());
        for (MqMessage message : pendingList) {
            try {
                dispatcher.dispatch(message.getId());
            } catch (Exception e) {
                // 单条失败不影响其它消息
                LOGGER.error("[outbox] 补偿投递异常 id={}", message.getId(), e);
            }
        }
    }
}
