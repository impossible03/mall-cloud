-- ============================================
-- AES TypeHandler 演示表（独立表，不污染业务数据）
-- ============================================
USE mall;

DROP TABLE IF EXISTS demo_user;

CREATE TABLE demo_user (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(50) NULL COMMENT '用户名（明文）',
    phone VARCHAR(128) NULL COMMENT '手机号（AES 密文存储，演示加解密）',
    PRIMARY KEY (id)
) ENGINE = InnoDB CHARACTER SET = utf8 COMMENT = 'AES TypeHandler 演示表';