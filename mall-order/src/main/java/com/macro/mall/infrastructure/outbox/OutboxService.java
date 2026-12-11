package com.macro.mall.infrastructure.outbox;

import com.macro.mall.infrastructure.outbox.mapper.MqMessageMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 本地消息表的**写入与投递入口**（业务代码只跟这个类打交道）。
 *
 * <h3>完整流程</h3>
 * 
 * <pre>
 *   业务方法（@Transactional）
 *     ├─ 写业务数据（如 sms_coupon_history 领券记录）
 *     └─ outboxService.prepare(...)          ← 登记消息，与业务数据同事务
 *   事务提交
 *     └─ afterCommit ──► 异步投递（快速路径，不阻塞用户请求）
 *                          │ 失败
 *                          ▼
 *                    定时任务扫描重投（兜底路径，见 OutboxRetryTask）
 * </pre>
 *
 * <h3>为什么投递要放在 afterCommit 之后</h3>
 * 如果「发消息/调远程」发生在事务提交**前**，一旦事务随后回滚，远程调用已经发生 →
 * 这就是典型的「本地回滚了、远程却改了」不一致。放在 afterCommit 里可以保证
 * **只有本地真正提交了，消息才可能出去**。
 */
@Service
public class OutboxService {

    private static final Logger LOGGER = LoggerFactory.getLogger(OutboxService.class);

    private final MqMessageMapper messageMapper;
    private final OutboxDispatcher dispatcher;
    private final ThreadPoolTaskExecutor outboxExecutor;

    public OutboxService(MqMessageMapper messageMapper,
            OutboxDispatcher dispatcher,
            @Qualifier("outboxExecutor") ThreadPoolTaskExecutor outboxExecutor) {
        this.messageMapper = messageMapper;
        this.dispatcher = dispatcher;
        this.outboxExecutor = outboxExecutor;
    }

    /**
     * 在**当前事务**里登记一条待投递消息（因此必须由带 {@code @Transactional} 的业务方法调用）。
     *
     * @return 消息 ID，同时作为消费端的幂等键
     */
    public Long prepare(String topic, String bizKey, String payload) {
        MqMessage message = new MqMessage();
        message.setTopic(topic);
        message.setBizKey(bizKey);
        message.setPayload(payload);
        messageMapper.insert(message);
        return message.getId();
    }

    /**
     * 注册「事务提交后再投递」：交给线程池异步执行，**不阻塞用户请求**。
     * 投递失败由定时任务兜底，所以这里即使线程池拒绝也只是记日志。
     */
    public void dispatchAfterCommit(Long messageId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    asyncDispatch(messageId);
                }
            });
        } else {
            // 没有活动事务（理论上不会走到，prepare 要求必须有事务）：直接投
            asyncDispatch(messageId);
        }
    }

    private void asyncDispatch(Long messageId) {
        try {
            outboxExecutor.execute(() -> dispatcher.dispatch(messageId));
        } catch (Exception e) {
            LOGGER.warn("[outbox] 异步投递提交失败，等待定时任务补偿 id={}", messageId, e);
        }
    }
}
