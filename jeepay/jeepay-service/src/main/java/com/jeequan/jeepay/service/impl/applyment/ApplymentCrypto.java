package com.jeequan.jeepay.service.impl.applyment;

import com.jeequan.jeepay.core.exception.BizException;
import com.jeequan.jeepay.core.utils.JeepayKit;
import org.springframework.stereotype.Component;
import javax.crypto.Cipher;
import javax.crypto.spec.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** 从项目统一 AES 配置派生进件用途密钥。AAD 绑定身份、申请及版本，防止密文跨单替换。 */
@Component
public class ApplymentCrypto {
    public String encrypt(String plain, String context) {
        try {
            byte[] iv = new byte[12]; new SecureRandom().nextBytes(iv);
            Cipher c = cipher(Cipher.ENCRYPT_MODE, iv, context, JeepayKit.getApplymentAesKey());
            byte[] encrypted = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return "v2:" + Base64.getEncoder().encodeToString(iv) + ":" + Base64.getEncoder().encodeToString(encrypted);
        } catch (Exception e) { throw new BizException("进件资料加密失败，请检查 JeepayKit 的统一加密配置"); }
    }
    public String decrypt(String value, String context) {
        if (value != null && value.startsWith("v1:")) throw new BizException("旧版进件密文需使用原独立密钥迁移后读取");
        try {
            return decryptWithKey(value, context, JeepayKit.getApplymentAesKey(), "v2");
        } catch (Exception e) { throw new BizException("进件资料解密失败，请检查密钥版本"); }
    }
    /** 一次性离线迁移入口，不作为接口或运行配置开放。返回新密文后由迁移事务保存。 */
    public String migrateLegacy(String value, String context, String legacyKeyBase64) {
        try {
            byte[] oldKey = Base64.getDecoder().decode(legacyKeyBase64);
            return encrypt(decryptWithKey(value, context, oldKey, "v1"), context);
        } catch (Exception e) { throw new BizException("旧版进件密文迁移失败，请核对原密钥和资料归属"); }
    }
    private String decryptWithKey(String value, String context, byte[] key, String version) throws Exception {
        String[] parts = value.split(":", -1);
        if (parts.length != 3 || !version.equals(parts[0])) throw new IllegalArgumentException();
        return new String(cipher(Cipher.DECRYPT_MODE, Base64.getDecoder().decode(parts[1]), context, key)
                .doFinal(Base64.getDecoder().decode(parts[2])), StandardCharsets.UTF_8);
    }
    private Cipher cipher(int mode, byte[] iv, String context, byte[] bytes) throws Exception {
        if (bytes.length != 32) throw new IllegalArgumentException();
        if (iv.length != 12) throw new IllegalArgumentException();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(bytes, "AES"), new GCMParameterSpec(128, iv));
        cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8)); return cipher;
    }
    public static String digest(String text) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
