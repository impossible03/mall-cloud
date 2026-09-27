-- mall-cloud 垂直拆库脚本（可重复执行）
--  只重建 mall_product / mall_order，绝不触碰原库 mall（回滚锚点）
DROP DATABASE IF EXISTS mall_product;

DROP DATABASE IF EXISTS mall_order;

CREATE DATABASE mall_product DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE DATABASE mall_order DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE mall_product.`cms_help` LIKE mall.`cms_help`;

INSERT INTO mall_product.`cms_help` SELECT * FROM mall.`cms_help`;

CREATE TABLE mall_product.`cms_help_category` LIKE mall.`cms_help_category`;

INSERT INTO
    mall_product.`cms_help_category`
SELECT *
FROM mall.`cms_help_category`;

CREATE TABLE mall_product.`cms_member_report` LIKE mall.`cms_member_report`;

INSERT INTO
    mall_product.`cms_member_report`
SELECT *
FROM mall.`cms_member_report`;

CREATE TABLE mall_product.`cms_prefrence_area` LIKE mall.`cms_prefrence_area`;

INSERT INTO
    mall_product.`cms_prefrence_area`
SELECT *
FROM mall.`cms_prefrence_area`;

CREATE TABLE mall_product.`cms_prefrence_area_product_relation` LIKE mall.`cms_prefrence_area_product_relation`;

INSERT INTO
    mall_product.`cms_prefrence_area_product_relation`
SELECT *
FROM mall.`cms_prefrence_area_product_relation`;

CREATE TABLE mall_product.`cms_subject` LIKE mall.`cms_subject`;

INSERT INTO
    mall_product.`cms_subject`
SELECT *
FROM mall.`cms_subject`;

CREATE TABLE mall_product.`cms_subject_category` LIKE mall.`cms_subject_category`;

INSERT INTO
    mall_product.`cms_subject_category`
SELECT *
FROM mall.`cms_subject_category`;

CREATE TABLE mall_product.`cms_subject_comment` LIKE mall.`cms_subject_comment`;

INSERT INTO
    mall_product.`cms_subject_comment`
SELECT *
FROM mall.`cms_subject_comment`;

CREATE TABLE mall_product.`cms_subject_product_relation` LIKE mall.`cms_subject_product_relation`;

INSERT INTO
    mall_product.`cms_subject_product_relation`
SELECT *
FROM mall.`cms_subject_product_relation`;

CREATE TABLE mall_product.`cms_topic` LIKE mall.`cms_topic`;

INSERT INTO mall_product.`cms_topic` SELECT * FROM mall.`cms_topic`;

CREATE TABLE mall_product.`cms_topic_category` LIKE mall.`cms_topic_category`;

INSERT INTO
    mall_product.`cms_topic_category`
SELECT *
FROM mall.`cms_topic_category`;

CREATE TABLE mall_product.`cms_topic_comment` LIKE mall.`cms_topic_comment`;

INSERT INTO
    mall_product.`cms_topic_comment`
SELECT *
FROM mall.`cms_topic_comment`;

CREATE TABLE mall_product.`pms_album` LIKE mall.`pms_album`;

INSERT INTO mall_product.`pms_album` SELECT * FROM mall.`pms_album`;

CREATE TABLE mall_product.`pms_album_pic` LIKE mall.`pms_album_pic`;

INSERT INTO
    mall_product.`pms_album_pic`
SELECT *
FROM mall.`pms_album_pic`;

CREATE TABLE mall_product.`pms_brand` LIKE mall.`pms_brand`;

INSERT INTO mall_product.`pms_brand` SELECT * FROM mall.`pms_brand`;

CREATE TABLE mall_product.`pms_comment` LIKE mall.`pms_comment`;

INSERT INTO
    mall_product.`pms_comment`
SELECT *
FROM mall.`pms_comment`;

CREATE TABLE mall_product.`pms_comment_replay` LIKE mall.`pms_comment_replay`;

INSERT INTO
    mall_product.`pms_comment_replay`
SELECT *
FROM mall.`pms_comment_replay`;

CREATE TABLE mall_product.`pms_feight_template` LIKE mall.`pms_feight_template`;

INSERT INTO
    mall_product.`pms_feight_template`
SELECT *
FROM mall.`pms_feight_template`;

CREATE TABLE mall_product.`pms_member_price` LIKE mall.`pms_member_price`;

INSERT INTO
    mall_product.`pms_member_price`
SELECT *
FROM mall.`pms_member_price`;

CREATE TABLE mall_product.`pms_product` LIKE mall.`pms_product`;

INSERT INTO
    mall_product.`pms_product`
SELECT *
FROM mall.`pms_product`;

CREATE TABLE mall_product.`pms_product_attribute` LIKE mall.`pms_product_attribute`;

INSERT INTO
    mall_product.`pms_product_attribute`
SELECT *
FROM mall.`pms_product_attribute`;

CREATE TABLE mall_product.`pms_product_attribute_category` LIKE mall.`pms_product_attribute_category`;

INSERT INTO
    mall_product.`pms_product_attribute_category`
SELECT *
FROM mall.`pms_product_attribute_category`;

CREATE TABLE mall_product.`pms_product_attribute_value` LIKE mall.`pms_product_attribute_value`;

INSERT INTO
    mall_product.`pms_product_attribute_value`
SELECT *
FROM mall.`pms_product_attribute_value`;

CREATE TABLE mall_product.`pms_product_category` LIKE mall.`pms_product_category`;

INSERT INTO
    mall_product.`pms_product_category`
SELECT *
FROM mall.`pms_product_category`;

CREATE TABLE mall_product.`pms_product_category_attribute_relation` LIKE mall.`pms_product_category_attribute_relation`;

INSERT INTO
    mall_product.`pms_product_category_attribute_relation`
SELECT *
FROM mall.`pms_product_category_attribute_relation`;

CREATE TABLE mall_product.`pms_product_full_reduction` LIKE mall.`pms_product_full_reduction`;

INSERT INTO
    mall_product.`pms_product_full_reduction`
SELECT *
FROM mall.`pms_product_full_reduction`;

CREATE TABLE mall_product.`pms_product_ladder` LIKE mall.`pms_product_ladder`;

INSERT INTO
    mall_product.`pms_product_ladder`
SELECT *
FROM mall.`pms_product_ladder`;

CREATE TABLE mall_product.`pms_product_operate_log` LIKE mall.`pms_product_operate_log`;

INSERT INTO
    mall_product.`pms_product_operate_log`
SELECT *
FROM mall.`pms_product_operate_log`;

CREATE TABLE mall_product.`pms_product_vertify_record` LIKE mall.`pms_product_vertify_record`;

INSERT INTO
    mall_product.`pms_product_vertify_record`
SELECT *
FROM mall.`pms_product_vertify_record`;

CREATE TABLE mall_product.`sms_coupon` LIKE mall.`sms_coupon`;

INSERT INTO
    mall_product.`sms_coupon`
SELECT *
FROM mall.`sms_coupon`;

CREATE TABLE mall_product.`sms_coupon_product_category_relation` LIKE mall.`sms_coupon_product_category_relation`;

INSERT INTO
    mall_product.`sms_coupon_product_category_relation`
SELECT *
FROM mall.`sms_coupon_product_category_relation`;

CREATE TABLE mall_product.`sms_coupon_product_relation` LIKE mall.`sms_coupon_product_relation`;

INSERT INTO
    mall_product.`sms_coupon_product_relation`
SELECT *
FROM mall.`sms_coupon_product_relation`;

CREATE TABLE mall_product.`sms_flash_promotion` LIKE mall.`sms_flash_promotion`;

INSERT INTO
    mall_product.`sms_flash_promotion`
SELECT *
FROM mall.`sms_flash_promotion`;

CREATE TABLE mall_product.`sms_flash_promotion_log` LIKE mall.`sms_flash_promotion_log`;

INSERT INTO
    mall_product.`sms_flash_promotion_log`
SELECT *
FROM mall.`sms_flash_promotion_log`;

CREATE TABLE mall_product.`sms_flash_promotion_product_relation` LIKE mall.`sms_flash_promotion_product_relation`;

INSERT INTO
    mall_product.`sms_flash_promotion_product_relation`
SELECT *
FROM mall.`sms_flash_promotion_product_relation`;

CREATE TABLE mall_product.`sms_flash_promotion_session` LIKE mall.`sms_flash_promotion_session`;

INSERT INTO
    mall_product.`sms_flash_promotion_session`
SELECT *
FROM mall.`sms_flash_promotion_session`;

CREATE TABLE mall_product.`sms_home_advertise` LIKE mall.`sms_home_advertise`;

INSERT INTO
    mall_product.`sms_home_advertise`
SELECT *
FROM mall.`sms_home_advertise`;

CREATE TABLE mall_product.`sms_home_brand` LIKE mall.`sms_home_brand`;

INSERT INTO
    mall_product.`sms_home_brand`
SELECT *
FROM mall.`sms_home_brand`;

CREATE TABLE mall_product.`sms_home_new_product` LIKE mall.`sms_home_new_product`;

INSERT INTO
    mall_product.`sms_home_new_product`
SELECT *
FROM mall.`sms_home_new_product`;

CREATE TABLE mall_product.`sms_home_recommend_product` LIKE mall.`sms_home_recommend_product`;

INSERT INTO
    mall_product.`sms_home_recommend_product`
SELECT *
FROM mall.`sms_home_recommend_product`;

CREATE TABLE mall_product.`sms_home_recommend_subject` LIKE mall.`sms_home_recommend_subject`;

INSERT INTO
    mall_product.`sms_home_recommend_subject`
SELECT *
FROM mall.`sms_home_recommend_subject`;

CREATE TABLE mall_order.`oms_cart_item` LIKE mall.`oms_cart_item`;

INSERT INTO
    mall_order.`oms_cart_item`
SELECT *
FROM mall.`oms_cart_item`;

CREATE TABLE mall_order.`oms_company_address` LIKE mall.`oms_company_address`;

INSERT INTO
    mall_order.`oms_company_address`
SELECT *
FROM mall.`oms_company_address`;

CREATE TABLE mall_order.`oms_order` LIKE mall.`oms_order`;

INSERT INTO mall_order.`oms_order` SELECT * FROM mall.`oms_order`;

CREATE TABLE mall_order.`oms_order_item` LIKE mall.`oms_order_item`;

INSERT INTO
    mall_order.`oms_order_item`
SELECT *
FROM mall.`oms_order_item`;

CREATE TABLE mall_order.`oms_order_operate_history` LIKE mall.`oms_order_operate_history`;

INSERT INTO
    mall_order.`oms_order_operate_history`
SELECT *
FROM mall.`oms_order_operate_history`;

CREATE TABLE mall_order.`oms_order_return_apply` LIKE mall.`oms_order_return_apply`;

INSERT INTO
    mall_order.`oms_order_return_apply`
SELECT *
FROM mall.`oms_order_return_apply`;

CREATE TABLE mall_order.`oms_order_return_reason` LIKE mall.`oms_order_return_reason`;

INSERT INTO
    mall_order.`oms_order_return_reason`
SELECT *
FROM mall.`oms_order_return_reason`;

CREATE TABLE mall_order.`oms_order_setting` LIKE mall.`oms_order_setting`;

INSERT INTO
    mall_order.`oms_order_setting`
SELECT *
FROM mall.`oms_order_setting`;

CREATE TABLE mall_order.`pms_sku_stock` LIKE mall.`pms_sku_stock`;

INSERT INTO
    mall_order.`pms_sku_stock`
SELECT *
FROM mall.`pms_sku_stock`;
-- ★ sms_coupon_history（会员领券记录）归订单库而非商品库：
--   ① 下单核销（改 use_status）必须与订单在同一本地事务；
--   ② 它与 ums_member（会员，在订单库）同域。
--   券模板 sms_coupon 及两张关联表则留在 mall_product（后台券管理端在 mall-product）。
CREATE TABLE mall_order.`sms_coupon_history` LIKE mall.`sms_coupon_history`;

INSERT INTO
    mall_order.`sms_coupon_history`
SELECT *
FROM mall.`sms_coupon_history`;

CREATE TABLE mall_order.`ums_admin` LIKE mall.`ums_admin`;

INSERT INTO mall_order.`ums_admin` SELECT * FROM mall.`ums_admin`;

CREATE TABLE mall_order.`ums_admin_login_log` LIKE mall.`ums_admin_login_log`;

INSERT INTO
    mall_order.`ums_admin_login_log`
SELECT *
FROM mall.`ums_admin_login_log`;

CREATE TABLE mall_order.`ums_admin_permission_relation` LIKE mall.`ums_admin_permission_relation`;

INSERT INTO
    mall_order.`ums_admin_permission_relation`
SELECT *
FROM mall.`ums_admin_permission_relation`;

CREATE TABLE mall_order.`ums_admin_role_relation` LIKE mall.`ums_admin_role_relation`;

INSERT INTO
    mall_order.`ums_admin_role_relation`
SELECT *
FROM mall.`ums_admin_role_relation`;

CREATE TABLE mall_order.`ums_growth_change_history` LIKE mall.`ums_growth_change_history`;

INSERT INTO
    mall_order.`ums_growth_change_history`
SELECT *
FROM mall.`ums_growth_change_history`;

CREATE TABLE mall_order.`ums_integration_change_history` LIKE mall.`ums_integration_change_history`;

INSERT INTO
    mall_order.`ums_integration_change_history`
SELECT *
FROM mall.`ums_integration_change_history`;

CREATE TABLE mall_order.`ums_integration_consume_setting` LIKE mall.`ums_integration_consume_setting`;

INSERT INTO
    mall_order.`ums_integration_consume_setting`
SELECT *
FROM mall.`ums_integration_consume_setting`;

CREATE TABLE mall_order.`ums_member` LIKE mall.`ums_member`;

INSERT INTO
    mall_order.`ums_member`
SELECT *
FROM mall.`ums_member`;

CREATE TABLE mall_order.`ums_member_level` LIKE mall.`ums_member_level`;

INSERT INTO
    mall_order.`ums_member_level`
SELECT *
FROM mall.`ums_member_level`;

CREATE TABLE mall_order.`ums_member_login_log` LIKE mall.`ums_member_login_log`;

INSERT INTO
    mall_order.`ums_member_login_log`
SELECT *
FROM mall.`ums_member_login_log`;

CREATE TABLE mall_order.`ums_member_member_tag_relation` LIKE mall.`ums_member_member_tag_relation`;

INSERT INTO
    mall_order.`ums_member_member_tag_relation`
SELECT *
FROM mall.`ums_member_member_tag_relation`;

CREATE TABLE mall_order.`ums_member_product_category_relation` LIKE mall.`ums_member_product_category_relation`;

INSERT INTO
    mall_order.`ums_member_product_category_relation`
SELECT *
FROM mall.`ums_member_product_category_relation`;

CREATE TABLE mall_order.`ums_member_receive_address` LIKE mall.`ums_member_receive_address`;

INSERT INTO
    mall_order.`ums_member_receive_address`
SELECT *
FROM mall.`ums_member_receive_address`;

CREATE TABLE mall_order.`ums_member_rule_setting` LIKE mall.`ums_member_rule_setting`;

INSERT INTO
    mall_order.`ums_member_rule_setting`
SELECT *
FROM mall.`ums_member_rule_setting`;

CREATE TABLE mall_order.`ums_member_statistics_info` LIKE mall.`ums_member_statistics_info`;

INSERT INTO
    mall_order.`ums_member_statistics_info`
SELECT *
FROM mall.`ums_member_statistics_info`;

CREATE TABLE mall_order.`ums_member_tag` LIKE mall.`ums_member_tag`;

INSERT INTO
    mall_order.`ums_member_tag`
SELECT *
FROM mall.`ums_member_tag`;

CREATE TABLE mall_order.`ums_member_task` LIKE mall.`ums_member_task`;

INSERT INTO
    mall_order.`ums_member_task`
SELECT *
FROM mall.`ums_member_task`;

CREATE TABLE mall_order.`ums_menu` LIKE mall.`ums_menu`;

INSERT INTO mall_order.`ums_menu` SELECT * FROM mall.`ums_menu`;

CREATE TABLE mall_order.`ums_permission` LIKE mall.`ums_permission`;

INSERT INTO
    mall_order.`ums_permission`
SELECT *
FROM mall.`ums_permission`;

CREATE TABLE mall_order.`ums_resource` LIKE mall.`ums_resource`;

INSERT INTO
    mall_order.`ums_resource`
SELECT *
FROM mall.`ums_resource`;

CREATE TABLE mall_order.`ums_resource_category` LIKE mall.`ums_resource_category`;

INSERT INTO
    mall_order.`ums_resource_category`
SELECT *
FROM mall.`ums_resource_category`;

CREATE TABLE mall_order.`ums_role` LIKE mall.`ums_role`;

INSERT INTO mall_order.`ums_role` SELECT * FROM mall.`ums_role`;

CREATE TABLE mall_order.`ums_role_menu_relation` LIKE mall.`ums_role_menu_relation`;

INSERT INTO
    mall_order.`ums_role_menu_relation`
SELECT *
FROM mall.`ums_role_menu_relation`;

CREATE TABLE mall_order.`ums_role_permission_relation` LIKE mall.`ums_role_permission_relation`;

INSERT INTO
    mall_order.`ums_role_permission_relation`
SELECT *
FROM mall.`ums_role_permission_relation`;

CREATE TABLE mall_order.`ums_role_resource_relation` LIKE mall.`ums_role_resource_relation`;

INSERT INTO
    mall_order.`ums_role_resource_relation`
SELECT *
FROM mall.`ums_role_resource_relation`;