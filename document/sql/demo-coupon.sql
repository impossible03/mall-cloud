-- ============================================================================
-- 跨服务一致性验证用：造一张「可领取」的测试券（写在 mall_product 库）
--
-- 为什么这些字段必须这么填（对应 UmsMemberCouponServiceImpl.add 的三道校验）：
--   · `count` > 0            → 否则直接报「优惠券已经领完了」
--   · `enable_time` <= now   → 否则报「优惠券还没到领取时间」；★ 不能为 NULL，会 NPE
--   · `per_limit` >= 1       → 每人限领张数（同一用户已领过会被拦）
--   · `start_time`/`end_time` 覆盖当前时间 → 否则前台「可领券」列表里根本不显示
--   · `use_type` = 0         → 全场通用，任何商品详情页都能看到这张券
-- ============================================================================

USE `mall_product`;

INSERT INTO `sms_coupon`
(`type`, `name`, `platform`, `count`, `amount`, `per_limit`, `min_point`,
 `start_time`, `end_time`, `use_type`, `note`,
 `publish_count`, `use_count`, `receive_count`, `enable_time`, `code`, `member_level`)
VALUES
(0, '测试券-满100减10', 0, 10, 10.00, 1, 100.00,
 DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_ADD(NOW(), INTERVAL 30 DAY), 0, '跨服务一致性验证用券',
 10, 0, 0, DATE_SUB(NOW(), INTERVAL 1 DAY), 'TEST-CONSISTENCY-01', 0);

SELECT LAST_INSERT_ID() AS new_coupon_id, '去前台领这张券' AS tip;
