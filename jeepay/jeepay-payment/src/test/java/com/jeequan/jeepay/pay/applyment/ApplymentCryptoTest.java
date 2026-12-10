package com.jeequan.jeepay.pay.applyment;

import com.jeequan.jeepay.core.exception.BizException;
import com.jeequan.jeepay.core.utils.JeepayKit;
import com.jeequan.jeepay.service.impl.applyment.ApplymentCrypto;
import org.junit.jupiter.api.Test;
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
    @Test void rejectsUnsupportedCipherVersions() {
        var crypto=new ApplymentCrypto();String cipher=crypto.encrypt("资料","revision:1:1");
        assertThrows(BizException.class,()->crypto.decrypt(cipher.replaceFirst("v2:","v1:"),"revision:1:1"));
    }
    @Test void projectEncryptionAndApplymentUseSeparateContexts() {
        String token = JeepayKit.aesEncode("existing-oauth-token");
        assertEquals("existing-oauth-token", JeepayKit.aesDecode(token));
        new ApplymentCrypto().encrypt("进件资料", "revision:1:1");
        assertEquals(token, JeepayKit.aesEncode("existing-oauth-token"));
    }
}
