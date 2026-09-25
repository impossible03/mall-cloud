package com.macro.mall.portal.dao;

import com.macro.mall.portal.domain.DemoUser;
import org.apache.ibatis.annotations.Param;

/**
 * AES TypeHandler 演示 DAO
 * 通过 XML 中字段级 typeHandler 指定 phone 字段走加解密
 */
public interface DemoUserDao {
    int insert(DemoUser user);

    DemoUser selectById(@Param("id") Long id);
}