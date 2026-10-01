-- ★ 拆库后这些表都在 mall_order 库（原来在 mall 库）。
--   mall 库还留着拆库前的旧副本，**不要动它**，它不参与运行。
USE mall_order;
-- ① 软删 test 会员所有购物车
UPDATE oms_cart_item SET delete_status = 1 WHERE member_id = 1;
-- ② 清掉 sku99 历史订单明细
DELETE FROM oms_order_item WHERE product_sku_id = 99;
-- ③ 重置 sku99 库存
UPDATE pms_sku_stock SET stock = 100, lock_stock = 0 WHERE id = 99;
-- ④ 插入 200 行 sku99 购物车（10×10×2 交叉连接 = 200 行，MySQL5.7 兼容）
INSERT INTO oms_cart_item
  (product_id, product_sku_id, member_id, quantity, price,
   product_name, product_sku_code, member_nickname, delete_status,
   product_category_id, product_brand, create_date)
SELECT 27, 99, 1, 1, 2999.00,
   '小米8 全面屏游戏智能手机 6GB+64GB 黑色 全网通4G 双卡双待',
   '201808270027002', 'test', 0, 19, '小米', NOW()
FROM
  (SELECT 1 n UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5
   UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9 UNION ALL SELECT 10) a,
  (SELECT 1 n UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5
   UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9 UNION ALL SELECT 10) b,
  (SELECT 1 n UNION ALL SELECT 2) c;
-- ⑤ 校验
SELECT COUNT(*) AS cart_count FROM oms_cart_item WHERE member_id=1 AND delete_status=0 AND product_sku_id=99;
SELECT id, stock, lock_stock FROM pms_sku_stock WHERE id=99;
SELECT CONCAT(MIN(id), ' ~ ', MAX(id)) AS id_range FROM oms_cart_item WHERE member_id=1 AND delete_status=0 AND product_sku_id=99;