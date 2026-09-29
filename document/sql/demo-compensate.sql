-- ============================================================================
-- 补偿路径验证：故意让「券数量扣减」失败，观察本地领券记录被自动回滚
--
-- 为什么要手动造数据：真实触发补偿只有一条路径 ——
--   「读券时 count>0（校验通过）→ 扣减时 count 已变 0（被别人抢完）」，
--   这是一个并发窗口，手工点不出来。所以直接把「消息」造出来，跳过读校验。
--
-- 构造思路：
--   ① 先在本地插一条领券记录（模拟 add() 已成功写入的那一步）
--   ② 再插一条待投递消息，指向一张**不存在**的券（99999）
--      —— 商品库的 `UPDATE ... WHERE count > 0` 必然影响 0 行 → decreaseCount 返回 0
--      —— 对 Outbox 来说这就是「业务明确失败」→ 标记已取消 + 回滚本地记录
--
-- ★ next_retry_time 故意设成 +60 秒：否则定时任务（每 5 秒一轮）会立刻处理完，
--   你来不及看到「记录还在」的初始状态。看完第①步再手动放开它。
-- ============================================================================

USE `mall_order`;

-- ① 造一条「本地已写入」的领券记录
INSERT INTO `sms_coupon_history`
(`coupon_id`, `member_id`, `coupon_code`, `member_nickname`, `get_type`, `create_time`, `use_status`)
VALUES (99999, 1, 'COMPENSATE-TEST', 'test', 1, NOW(), 0);
SET @hid = LAST_INSERT_ID();

-- ② 造一条待投递消息（60 秒内不会被定时任务捡走）
INSERT INTO `mq_message`
(`topic`, `biz_key`, `payload`, `status`, `retry_count`, `next_retry_time`, `create_time`, `update_time`)
VALUES ('COUPON_DECREASE', '99999:1',
        CONCAT('{"couponId":99999,"couponHistoryId":', @hid, '}'),
        0, 0, DATE_ADD(NOW(), INTERVAL 60 SECOND), NOW(), NOW());
SET @mid = LAST_INSERT_ID();

SELECT @hid AS history_id, @mid AS message_id, '先查第①步，再放开 next_retry_time' AS tip;
