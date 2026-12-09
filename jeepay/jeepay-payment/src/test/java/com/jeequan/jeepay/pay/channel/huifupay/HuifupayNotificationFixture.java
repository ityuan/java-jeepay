package com.jeequan.jeepay.pay.channel.huifupay;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

/** 独立模拟汇付对异步参数原文签名，不调用被测通道的排序或签名工具。 */
public final class HuifupayNotificationFixture {
    private HuifupayNotificationFixture() {}

    public static String signRaw(String rawData, String privateKey) throws Exception {
        var key = KeyFactory.getInstance("RSA").generatePrivate(
                new PKCS8EncodedKeySpec(Base64.getDecoder().decode(privateKey)));
        var signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(key);
        signature.update(rawData.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(signature.sign());
    }
}
