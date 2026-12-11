package com.macro.mall.infrastructure.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.mapper.SmsCouponHistoryMapper;
import com.macro.mall.infrastructure.feign.CouponInternalClient;
import com.macro.mall.infrastructure.outbox.MqMessage;
import com.macro.mall.infrastructure.outbox.OutboxHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 「券数量扣减」的 Outbox 处理器 —— 领券链路跨服务一致性的**执行端**。
 *
 * <h3>它解决的是哪个不一致</h3>
 * <pre>
 *   会员领券 = 写本地领券记录（order 库） + 扣券模板数量（product 库）
 *   两个库、两个服务，没有分布式事务。
 *   旧写法是「同步调 Feign 扣减，失败就抛异常回滚本地」——
 *   一旦出现「远程扣成功、本地却回滚」（网络超时导致误判、后续逻辑异常），
 *   券就白扣了，而且**没有任何补偿**。
 * </pre>
 * 现在改成：本地事务先落「领券记录 + 待扣减消息」，事务提交后再异步扣减。
 *
 * <h3>三段职责</h3>
 * <ol>
 *   <li>{@link #toJson}：发布方序列化消息体；</li>
 *   <li>{@link #deliver}：真正调商品服务扣减，并带上幂等键（消息 ID）；</li>
 *   <li>{@link #compensate}：确认远程**没扣成**时，回滚本地领券记录。</li>
 * </ol>
 */
@Component
public class CouponDeductHandler implements OutboxHandler {

    /** 消息主题：把商品库的券模板数量扣 1 */
    public static final String TOPIC = "COUPON_DECREASE";

    private static final Logger LOGGER = LoggerFactory.getLogger(CouponDeductHandler.class);

    private final CouponInternalClient couponInternalClient;
    private final SmsCouponHistoryMapper couponHistoryMapper;
    private final ObjectMapper objectMapper;

    public CouponDeductHandler(CouponInternalClient couponInternalClient,
                               SmsCouponHistoryMapper couponHistoryMapper,
                               ObjectMapper objectMapper) {
        this.couponInternalClient = couponInternalClient;
        this.couponHistoryMapper = couponHistoryMapper;
        this.objectMapper = objectMapper;
    }

    @Override
    public String topic() {
        return TOPIC;
    }

    @Override
    public boolean deliver(MqMessage message) {
        Payload payload = parse(message.getPayload());
        // ★ requestId 用消息 ID：商品服务按它做幂等去重，
        //   因此「至少一次投递」不会变成「重复扣减」。
        int result = couponInternalClient.decreaseCount(payload.couponId(), String.valueOf(message.getId()));
        if (result > 0) {
            return true;
        }
        LOGGER.warn("[coupon-deduct] 券已被领完，准备回滚本地领券记录 couponId={} couponHistoryId={}",
                payload.couponId(), payload.couponHistoryId());
        return false;
    }

    @Override
    public void compensate(MqMessage message) {
        Payload payload = parse(message.getPayload());
        if (payload.couponHistoryId() == null) {
            return;
        }
        // 远程没扣成 → 本地也不能留着这张券，否则就是「领到了券但券没减量」的超发
        couponHistoryMapper.deleteByPrimaryKey(payload.couponHistoryId());
        LOGGER.warn("[coupon-deduct] 已回滚本地领券记录 couponHistoryId={}", payload.couponHistoryId());
    }

    /** 发布方调用：把消息体序列化成 JSON 字符串 */
    public String toJson(Long couponId, Long couponHistoryId) {
        try {
            return objectMapper.writeValueAsString(new Payload(couponId, couponHistoryId));
        } catch (Exception e) {
            throw new IllegalStateException("序列化领券扣减消息失败", e);
        }
    }

    private Payload parse(String json) {
        try {
            return objectMapper.readValue(json, Payload.class);
        } catch (Exception e) {
            throw new IllegalStateException("解析领券扣减消息失败: " + json, e);
        }
    }

    /**
     * 消息体：一次「扣减券数量」所需的全部信息。
     * {@code couponHistoryId} 专用于补偿时删除本地领券记录。
     */
    public record Payload(Long couponId, Long couponHistoryId) {
    }
}
