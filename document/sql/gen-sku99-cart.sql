-- ============================================
-- 压测准备：为 test 会员（member_id=1）造 200 个独立购物车商品（sku 99, quantity 1）
-- 目的：200 线程并发各自独占一个 cartId，抢同一个 sku99（库存 100），验证防超卖
-- ============================================

-- ① 先软删 test 会员现有购物车（避免历史脏数据干扰，如之前 quantity=500 那条 118）
UPDATE mall.oms_cart_item SET delete_status = 1 WHERE member_id = 1;

-- ② 造 200 行（sku 99, product 27, quantity 1）
-- 说明：product_sku_code = sku99 的 sku_code；price 取 sku99 的价格
INSERT INTO mall.oms_cart_item
  (product_id, product_sku_id, member_id, quantity, price,
   product_name, product_sku_code, member_nickname, delete_status,
   product_category_id, product_brand, create_date)
SELECT
  27, 99, 1, 1, 2999.00,
  '小米8 全面屏游戏智能手机 6GB+64GB 黑色 全网通4G 双卡双待',
  '201808270027002', 'test', 0,
  19, '小米', NOW()
FROM
  (SELECT 0 n UNION SELECT 1 UNION SELECT 2 UNION SELECT 3 UNION SELECT 4 UNION SELECT 5
   UNION SELECT 6 UNION SELECT 7 UNION SELECT 8 UNION SELECT 9) a
CROSS JOIN
  (SELECT 0 m UNION SELECT 1 UNION SELECT 2 UNION SELECT 3 UNION SELECT 4 UNION SELECT 5
   UNION SELECT 6 UNION SELECT 7 UNION SELECT 8 UNION SELECT 9) b
CROSS JOIN
  (SELECT 0 k UNION SELECT 0 UNION SELECT 0 UNION SELECT 0 UNION SELECT 0 UNION SELECT 0
   UNION SELECT 0 UNION SELECT 0 UNION SELECT 0 UNION SELECT 0) c
LIMIT 200; -- 只要 200 行（源产生了 1000 行交叉，截断为 200）

-- ③ 校验造了多少行（应得 200 行）
SELECT COUNT(*) AS cart_count FROM mall.oms_cart_item WHERE member_id = 1 AND delete_status = 0;