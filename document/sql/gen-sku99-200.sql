-- ============================================
-- 防超卖压测数据准备：200 并发 / sku99 / 库存 100
-- 1. 软删 test 会员(member_id=1) 旧购物车（避免历史已删数据干扰）
-- 2. sku99 库存重置为 100
-- 3. 用存储过程精确插入 200 行 sku99 购物车（每行 quantity=1，独立 cartId）
-- ============================================

-- ① 软删旧的购物车（delete_status=1）
UPDATE mall.oms_cart_item SET delete_status = 1 WHERE member_id = 1;

-- ② sku99 库存重置：stock=100, lock_stock=0（可售=100）
UPDATE mall.pms_sku_stock SET stock = 100, lock_stock = 0 WHERE id = 99;

-- ③ 存储过程精确插 200 行 sku99（product_id=27）购物车
CREATE PROCEDURE fill_sku99_cart()
BEGIN
  DECLARE i INT DEFAULT 0;
  WHILE i < 200 DO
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

CALL fill_sku99_cart();
DROP PROCEDURE fill_sku99_cart;

-- ④ 校验：购物车数量应=200，库存=100
SELECT COUNT(*) AS cart_count FROM mall.oms_cart_item WHERE member_id=1 AND delete_status=0 AND product_sku_id=99;
SELECT id, stock, lock_stock FROM mall.pms_sku_stock WHERE id=99;