package com.jeequan.jeepay.pay.channel.huifupay;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.*;
import java.util.Base64;
import java.util.TreeMap;

/** 请求和同步响应按 data 首层排序；异步通知使用收到的原文验签。 */
public final class HuifupaySignUtils {
    private HuifupaySignUtils() {}

    public static String canonical(String json) {
        return JSON.toJSONString(JSONObject.parseObject(json, TreeMap.class));
    }

    public static String sign(String json, String privateKey) throws GeneralSecurityException {
        PrivateKey key = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(keyBytes(privateKey)));
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(key);
        signature.update(canonical(json).getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(signature.sign());
    }

    public static boolean verifyResponse(String json, String sign, String publicKey) {
        try {
            return verifyNotification(canonical(json), sign, publicKey);
        } catch (Exception e) {
            return false;
        }
    }

    /** 原文是已解码的 data/resp_data 参数值，不能重新排序、序列化或 trim。 */
    public static boolean verifyNotification(String rawData, String sign, String publicKey) {
        try {
            PublicKey key = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(keyBytes(publicKey)));
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initVerify(key);
            signature.update(rawData.getBytes(StandardCharsets.UTF_8));
            return signature.verify(Base64.getDecoder().decode(sign));
        } catch (Exception e) {
            return false;
        }
    }

    private static byte[] keyBytes(String pem) {
        return Base64.getDecoder().decode(pem.replaceAll("-----BEGIN [^-]+-----|-----END [^-]+-----|\\s", ""));
    }
}
