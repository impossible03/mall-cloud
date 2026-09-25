package com.macro.mall.portal.domain;

import lombok.Data;

/**
 * AES TypeHandler 演示实体
 * phone 字段入库为密文，读出来自动解密成明文，业务无感知
 */
@Data
public class DemoUser {
    private Long id;
    private String name;
    private String phone; // 此字段走 AesTypeHandler（写加密、读解密）
}