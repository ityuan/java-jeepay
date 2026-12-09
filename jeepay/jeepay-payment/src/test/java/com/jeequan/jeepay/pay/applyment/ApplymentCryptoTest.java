package com.jeequan.jeepay.pay.applyment;

import com.jeequan.jeepay.core.exception.BizException;
import com.jeequan.jeepay.core.utils.JeepayKit;
import com.jeequan.jeepay.service.impl.applyment.ApplymentCrypto;
import org.junit.jupiter.api.Test;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import static org.junit.jupiter.api.Assertions.*;

class ApplymentCryptoTest {
    @Test void servicesUseProjectKeyWithoutEnvironmentAndKeepRandomAuthenticatedEncryption() {
        var first = new ApplymentCrypto(); var second = new ApplymentCrypto();
        String context = "revision:12:1", plain = "进件资料";
        String a = first.encrypt(plain, context), b = first.encrypt(plain, context);
        assertTrue(a.startsWith("v2:")); assertNotEquals(a, b);
        assertEquals(plain, second.decrypt(a, context));
        assertEquals(32, JeepayKit.getApplymentAesKey().length);
        assertThrows(BizException.class, () -> second.decrypt(a, "revision:13:1"));
        String[] parts = a.split(":"); byte[] body = Base64.getDecoder().decode(parts[2]); body[0] ^= 1;
        assertThrows(BizException.class, () -> second.decrypt(parts[0] + ":" + parts[1] + ":" + Base64.getEncoder().encodeToString(body), context));
    }
    @Test void oldIndependentKeyCipherRequiresExplicitMigrationAndOriginalKey() throws Exception {
        // 使用此前 v1 的独立 AES-256-GCM 格式构造测试资料，不连接数据库。
        byte[] oldKey = new byte[32], iv = new byte[12]; oldKey[0] = 17;
        String context = "material:7";
        Cipher oldCipher = Cipher.getInstance("AES/GCM/NoPadding");
        oldCipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(oldKey, "AES"), new GCMParameterSpec(128, iv));
        oldCipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
        String legacy = "v1:" + Base64.getEncoder().encodeToString(iv) + ":" + Base64.getEncoder().encodeToString(oldCipher.doFinal("旧资料".getBytes(StandardCharsets.UTF_8)));
        var crypto = new ApplymentCrypto();
        assertTrue(assertThrows(BizException.class, () -> crypto.decrypt(legacy, context)).getMessage().contains("迁移"));
        String migrated = crypto.migrateLegacy(legacy, context, Base64.getEncoder().encodeToString(oldKey));
        assertTrue(migrated.startsWith("v2:")); assertEquals("旧资料", crypto.decrypt(migrated, context));
        assertThrows(BizException.class, () -> crypto.migrateLegacy(legacy, context, Base64.getEncoder().encodeToString(new byte[32])));
        assertThrows(BizException.class, () -> crypto.migrateLegacy(legacy, "material:8", Base64.getEncoder().encodeToString(oldKey)));
    }
    @Test void existingJeepayEncryptionRemainsCompatible() {
        String token = JeepayKit.aesEncode("existing-oauth-token");
        assertEquals("existing-oauth-token", JeepayKit.aesDecode(token));
        new ApplymentCrypto().encrypt("进件资料", "revision:1:1");
        assertEquals(token, JeepayKit.aesEncode("existing-oauth-token"));
    }
}
