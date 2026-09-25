-- ============================================
-- 压测补充：为 test 会员(member_id=1) 再补 100 个独立购物车商品(sku 99, quantity 1)
-- 目的：与上次 100 个合并成 200 个 cartId，200 线程并发抢同一 sku99(库存100) 验证防超卖
-- 方式：存储过程循环精确插入 100 行（避免 INSERT...SELECT...LIMIT 数量不可控）
-- ============================================

-- ① 用存储过程循环插 100 行（精确 100 行）
CREATE PROCEDURE fill_cart100()
BEGIN
  DECLARE i INT DEFAULT 0;
  WHILE i < 100 DO
    INSERT INTO mall.oms_cart_item
      (product_id, product_sku_id, member_id, quantity, price,
       product_name, product_sku_code, member_nickname, delete_status,
       product_category_id, product_brand, create_date)
    VALUES
      (27, 99, 1, 1, 2999.00,
       '小米8 全面屏游戏智能手机 6GB+64GB 黑色 全网通4G 双卡双待',
       '201808270027002', 'test', 0, 19, '小米', NOW());
    SET i = i + 1;
  END WHILE;
END;

-- ② 执行
CALL fill_cart100();

-- ③ 清理存储过程（一次性工具，用完删）
DROP PROCEDURE fill_cart100;

-- ④ 校验总行数（应为上次 100 + 本次 100 = 200）
SELECT COUNT(*) AS cart_count FROM mall.oms_cart_item WHERE member_id = 1 AND delete_status = 0;