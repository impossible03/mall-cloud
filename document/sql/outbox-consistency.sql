-- ============================================================================
-- 跨服务数据一致性改造（领券链路）
--   order 库：本地消息表 mq_message（Outbox）
--   product 库：幂等日志表 coupon_receive_log（消费端去重）
--
-- 背景：拆库后「会员领券」是一次**跨服务写** ——
--   领券记录 sms_coupon_history 在 mall_order，券模板数量 sms_coupon 在 mall_product，
--   一次请求要写两个库，而本地 @Transactional 只管得住自己的库。
--   方案：本地事务内落「领券记录 + 待投递消息」→ 事务提交后异步投递 →
--         定时任务扫描重试兜底 → 消费端按 requestId 幂等去重。
--
-- 执行顺序：两个库分别执行（脚本里已用 USE 切换）
-- ============================================================================

USE `mall_order`;

CREATE TABLE IF NOT EXISTS `mq_message` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '消息ID，同时作为跨服务调用的幂等键（requestId）',
    `topic` VARCHAR(64) NOT NULL COMMENT '消息主题，如 COUPON_DECREASE',
    `biz_key` VARCHAR(128) NOT NULL COMMENT '业务键（便于排查，如 couponId:memberId）',
    `payload` VARCHAR(1024) NOT NULL COMMENT '消息体（JSON）',
    `status` TINYINT NOT NULL DEFAULT 0 COMMENT '0=待投递 1=投递中 2=已完成 3=已取消（业务明确失败，已补偿本地） 4=投递失败（超重试上限，待人工）',
    `retry_count` INT NOT NULL DEFAULT 0 COMMENT '已重试次数',
    `next_retry_time` DATETIME DEFAULT NULL COMMENT '下次可投递时间（退避用）',
    `error_msg` VARCHAR(512) DEFAULT NULL COMMENT '最后一次失败原因',
    `create_time` DATETIME NOT NULL COMMENT '创建时间',
    `update_time` DATETIME NOT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_status_next_retry` (`status`, `next_retry_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '本地消息表（Outbox）：保证本地事务与跨服务调用的最终一致性';

USE `mall_product`;

CREATE TABLE IF NOT EXISTS `coupon_receive_log` (
    `request_id` VARCHAR(64) NOT NULL COMMENT '幂等键（= 上游 mq_message.id）',
    `coupon_id` BIGINT NOT NULL COMMENT '优惠券ID',
    `result` INT DEFAULT NULL COMMENT '扣减结果：1=扣减成功 0=券已领完',
    `create_time` DATETIME NOT NULL COMMENT '创建时间',
    PRIMARY KEY (`request_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '领券扣减幂等日志：同一 requestId 只允许扣减一次（消费端幂等）';