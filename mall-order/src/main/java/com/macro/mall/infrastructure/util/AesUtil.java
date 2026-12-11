package com.macro.mall.infrastructure.util;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * AES 加解密工具（演示用）
 * <p>
 * 注意：这是演示版（ECB + 固定密钥），仅用于理解 TypeHandler 加解密闭环。
 * 生产应使用 CBC/GCM + 随机 IV + 密钥托管（如 KMS），并避免硬编码密钥。
 */
public class AesUtil {

    /** 演示用 16 字节密钥（AES-128） */
    private static final String KEY = "mall-demo-key-01"; // 16 字节

    private static SecretKeySpec secretKey() {
        return new SecretKeySpec(KEY.getBytes(StandardCharsets.UTF_8), "AES");
    }

    /** 加密：明文 -> Base64(AES密文) */
    public static String encrypt(String plainText) {
        try {
            if (plainText == null) {
                return null;
            }
            Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
            cipher.init(Cipher.ENCRYPT_MODE, secretKey());
            byte[] encrypted = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(encrypted);
        } catch (Exception e) {
            throw new RuntimeException("AES 加密失败", e);
        }
    }

    /** 解密：Base64(AES密文) -> 明文 */
    public static String decrypt(String cipherText) {
        try {
            if (cipherText == null) {
                return null;
            }
            Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE, secretKey());
            byte[] decrypted = cipher.doFinal(Base64.getDecoder().decode(cipherText));
            return new String(decrypted, StandardCharsets.UTF_8);
        } catch (Exception e) {
            // 兼容：库里已有历史明文（未加密数据）直接返回原值，避免读历史数据报错
            return cipherText;
        }
    }
}