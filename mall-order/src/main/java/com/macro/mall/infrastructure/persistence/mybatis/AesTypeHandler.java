package com.macro.mall.infrastructure.persistence.mybatis;

import com.macro.mall.infrastructure.util.AesUtil;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * AES 加解密 TypeHandler（演示）
 * <p>
 * 核心：set 时把 Java 明文加密后写库；get 时把库中密文解密回 Java 明文。
 * 业务代码无感知，只对声明了该 handler 的字段生效，不影响其他 String 字段。
 * <p>
 * 使用方式（XML 局部指定，推荐，避免影响全项目 String 字段）：
 * <pre>
 * &lt;insert&gt; values (#{phone, typeHandler=com.macro.mall.infrastructure.persistence.mybatis.AesTypeHandler}) &lt;/insert&gt;
 * &lt;resultMap&gt; &lt;result column="phone" property="phone"
 *              typeHandler="com.macro.mall.infrastructure.persistence.mybatis.AesTypeHandler"/&gt; &lt;/resultMap&gt;
 * </pre>
 */
public class AesTypeHandler extends BaseTypeHandler<String> {

    /** 写库：加密 */
    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, String parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setString(i, AesUtil.encrypt(parameter));
    }

    /** 读库：解密（按列名） */
    @Override
    public String getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return AesUtil.decrypt(rs.getString(columnName));
    }

    /** 读库：解密（按下标） */
    @Override
    public String getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return AesUtil.decrypt(rs.getString(columnIndex));
    }

    /** 读库：解密（存储过程） */
    @Override
    public String getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return AesUtil.decrypt(cs.getString(columnIndex));
    }
}