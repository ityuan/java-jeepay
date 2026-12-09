package com.jeequan.jeepay.pay.channel.huifupay;

import com.alibaba.fastjson.JSONObject;
import org.junit.jupiter.api.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;
import static com.jeequan.jeepay.pay.channel.huifupay.HuifupayTestSupport.*;

class HuifupayPictureDiagnosticsTest {
    static String[] keyPair;
    @BeforeAll static void init() throws Exception { keyPair = keys(); }
    static class Client extends HuifupayClient {
        String response;
        @Override protected String sendMultipart(URI uri, String boundary, byte[] bytes) {
            assertEquals("/v2/supplementary/picture", uri.getPath());
            String request = new String(bytes, StandardCharsets.UTF_8);
            assertFalse(request.contains("name=\"sign\""));
            assertTrue(request.contains("name=\"sys_id\""));
            assertTrue(request.contains("name=\"product_id\""));
            assertTrue(request.contains("name=\"file\""));
            return response;
        }
        @Override protected String send(URI uri, String request) { return response; }
    }
    @Test void documentedUnsignedPictureSuccessDoesNotRequireSignatureButOtherApisStillDo() throws Exception {
        var client = new Client();
        client.response = "{\"data\":{\"resp_code\":\"00000000\",\"file_id\":\"FILE-OK\"}}";
        var data = JSONObject.parseObject("{\"file_type\":\"F41\",\"req_seq_id\":\"TEST\",\"req_date\":\"20261208\"}");
        assertEquals("FILE-OK", client.picture(config(keyPair).isv(), data, new byte[]{1}, "image/png").getString("file_id"));
        var error = assertThrows(HuifupayResponseException.class, () -> client.post(config(keyPair).isv(), "/v2/merchant/basicdata/indv", data));
        assertTrue(error.taskErrorCode().contains("MISSING_SIGNATURE"));
    }
    @Test void unsignedUploadCannotSucceedWithoutCodeFileIdOrMatchingReturnedContext() {
        var client = new Client();
        String[] bad = {"not-json-secret", "{}", "{\"data\":[]}", "{\"data\":{\"resp_code\":\"00000000\"}}", "{\"data\":{\"resp_code\":\"BAD\",\"file_id\":\"id\"}}", "{\"data\":{\"resp_code\":\"00000000\",\"file_id\":\"id\",\"req_seq_id\":\"wrong\"}}"};
        for (String raw : bad) {
            client.response = raw;
            var failure = assertThrows(HuifupayResponseException.class, () -> client.picture(config(keyPair).isv(), new JSONObject(), new byte[]{1}, "image/png"));
            assertFalse(failure.getMessage().contains("not-json-secret"));
            assertTrue(failure.taskErrorCode().length() <= 64);
        }
    }
    @Test void failureDiagnosticsOnlyExposeWhitelistedCodeAndClassification() {
        var client = new Client();
        String sensitive = "张某 13812345678 110101199001010011 PRIVATE-KEY-SECRET";
        JSONObject body = new JSONObject(); body.put("resp_code", "10000001"); body.put("resp_desc", "产品参数错误 " + sensitive); body.put("file_id", sensitive); body.put("privateKey", sensitive);
        JSONObject envelope = new JSONObject(); envelope.put("data", body); envelope.put("request", sensitive);
        client.response = envelope.toJSONString();
        var failure = assertThrows(HuifupayResponseException.class, () -> client.picture(config(keyPair).isv(), new JSONObject(), new byte[]{1}, "image/png"));
        assertEquals("HF_CHANNEL_REJECTED_10000001", failure.taskErrorCode());
        assertTrue(failure.safeSummary().contains("PRODUCT"));
        for (String token : new String[]{"张某", "13812345678", "110101199001010011", "PRIVATE-KEY-SECRET", "file_id", "privateKey"}) assertFalse(failure.getMessage().contains(token));
        assertNull(failure.getCause());
    }
}
