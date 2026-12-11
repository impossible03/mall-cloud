package com.macro.mall.infrastructure.outbox;

/**
 * Outbox 消息处理器：**每种 topic 一个实现**，由 Spring 自动收集进 {@link OutboxDispatcher}。
 *
 * <p>把「状态机」（重试/幂等/抢占，见 Dispatcher）和「业务动作」（真正的跨服务调用）
 * 分开，Dispatcher 不需要知道任何业务细节。
 */
public interface OutboxHandler {

    /** 该处理器负责的 topic，与 {@link MqMessage#getTopic()} 对应 */
    String topic();

    /**
     * 执行真正的跨服务调用。
     *
     * @return {@code true}=调用成功；{@code false}=**业务上明确失败**
     *         （例如券已被领完，再重试一万次也没用）→ Dispatcher 会标记「已取消」并调用 {@link #compensate}
     * @throws RuntimeException 技术性失败（服务不可用、网络超时）→ 走重试
     */
    boolean deliver(MqMessage message);

    /**
     * {@link #deliver} 返回 {@code false} 时的**本地补偿**：把本地已经写入的状态回滚掉，
     * 保证「远程没成功，本地也不留痕」。
     */
    default void compensate(MqMessage message) {
    }
}
