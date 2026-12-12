package com.jeequan.jeepay.pay.channel.huifupay;

import com.alibaba.fastjson.JSONObject;
import com.jeequan.jeepay.core.model.params.IsvParams;
import com.jeequan.jeepay.core.model.params.IsvsubMchParams;
import com.jeequan.jeepay.core.model.params.huifupay.*;
import com.jeequan.jeepay.pay.rqrs.msg.ChannelRetMsg;
import org.junit.jupiter.api.*;
import java.net.URI;
import static org.junit.jupiter.api.Assertions.*;
import static com.jeequan.jeepay.pay.channel.huifupay.HuifupayTestSupport.*;

class HuifupayProtocolTest {
    static String[] keys;
    @BeforeAll static void init() throws Exception { keys = keys(); }

    @Test void applymentLogsExactWireBodyBeforeTransportFailureWithoutMasking() throws Exception {
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(HuifupayClient.class);
        var appender = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        var previousLevel = logger.getLevel();
        boolean previousAdditive = logger.isAdditive();
        appender.start(); logger.addAppender(appender);
        logger.setLevel(ch.qos.logback.classic.Level.INFO); logger.setAdditive(false);
        try {
            var isv = config(keys).isv();
            // Business endpoints validate provider-controlled UnionPay rates before transport.
            isv.setApplymentUnionDebitFeeRate("0.38");
            isv.setApplymentUnionCreditFeeRateUp("0.60");
            isv.setApplymentUnionCreditFeeRateDown("0.60");
            String[] sent = new String[1];
            var client = new HuifupayClient() {
                @Override protected String send(URI uri, String json) throws Exception {
                    sent[0] = json;
                    throw new java.io.IOException("simulated transport failure");
                }
            };
            var data = new JSONObject();
            data.put("req_seq_id", "AR-LOG-TEST");
            data.put("legal_cert_no", "TEST_CERT_VALUE");
            data.put("card_info", "{\"card_no\":\"TEST_CARD_VALUE\"}");
            for (String path : java.util.List.of("/v2/merchant/basicdata/ent", "/v2/merchant/basicdata/indv",
                    "/v2/merchant/basicdata/modify", "/v2/merchant/busi/open", "/v2/merchant/busi/modify")) {
                appender.list.clear();
                assertThrows(java.io.IOException.class, () -> client.post(isv, path, data));
                assertEquals(1, appender.list.size());
                String message = appender.list.get(0).getFormattedMessage();
                assertEquals("Huifu applyment request path=" + path + " parameters=" + sent[0], message);
                JSONObject envelope = JSONObject.parseObject(sent[0]);
                assertEquals("TEST_CERT_VALUE", envelope.getJSONObject("data").getString("legal_cert_no"));
                assertEquals(data.getString("card_info"), envelope.getJSONObject("data").getString("card_info"));
                assertNotNull(envelope.getString("sign"));
                assertFalse(message.contains(keys[0]));
                assertFalse(message.contains(keys[1]));
                assertFalse(message.contains("[REDACTED]"));
            }
            appender.list.clear();
            assertThrows(java.io.IOException.class, () -> client.post(config(keys).isv(), HuifupayClient.JSPAY, data));
            assertTrue(appender.list.isEmpty());
        } finally {
            logger.detachAppender(appender); appender.stop();
            logger.setLevel(previousLevel); logger.setAdditive(previousAdditive);
        }
    }

    @Test void asynchronousVerificationPreservesOriginalOrderWhitespaceAndEscapes() throws Exception {
        String raw = "{\"z\":\"汉字 空格\", \"a\":\"{\\\"z\\\":1,\\\"a\\\":2}\"}\n";
        String sign = HuifupayNotificationFixture.signRaw(raw, keys[0]);
        String publicPem = "-----BEGIN PUBLIC KEY-----\n" + keys[1] + "\n-----END PUBLIC KEY-----";
        assertTrue(HuifupaySignUtils.verifyNotification(raw, sign, publicPem));
        assertFalse(HuifupaySignUtils.verifyResponse(raw, sign, publicPem));
        assertFalse(HuifupaySignUtils.verifyNotification(HuifupaySignUtils.canonical(raw), sign, publicPem));
        assertFalse(HuifupaySignUtils.verifyNotification(raw.trim(), sign, publicPem));
        assertFalse(HuifupaySignUtils.verifyNotification(raw.replace("汉字", "篡改"), sign, publicPem));
        assertFalse(HuifupaySignUtils.verifyNotification(raw, sign, keys()[1]));
        assertFalse(HuifupaySignUtils.verifyNotification(raw, "invalid", publicPem));
        assertFalse(HuifupaySignUtils.verifyNotification(null, sign, publicPem));
    }

    @Test void rsaCanonicalizationPemAndTampering() throws Exception {
        String json = "{\"z\":\"汉字 空格\",\"a\":\"{\\\"z\\\":1,\\\"a\\\":2}\"}";
        String canonical = HuifupaySignUtils.canonical(json);
        assertTrue(canonical.startsWith("{\"a\":"));
        assertTrue(canonical.contains("汉字 空格"));
        String privatePem = "-----BEGIN PRIVATE KEY-----\n" + keys[0] + "\n-----END PRIVATE KEY-----";
        String publicPem = "-----BEGIN PUBLIC KEY-----\n" + keys[1] + "\n-----END PUBLIC KEY-----";
        String sign = HuifupaySignUtils.sign(json, privatePem);
        assertTrue(HuifupaySignUtils.verifyResponse(canonical, sign, publicPem));
        assertFalse(HuifupaySignUtils.verifyResponse(json.replace("汉字", "篡改"), sign, publicPem));
        assertFalse(HuifupaySignUtils.verifyResponse(json, sign, keys()[1]));
        assertFalse(HuifupaySignUtils.verifyResponse(json, "bad-sign", publicPem));
    }
    @Test void clientSignsDataAndRejectsUnsignedOrTamperedResponses() throws Exception {
        HuifupayConfig config = config(keys);
        class FakeClient extends HuifupayClient {
            boolean tamper;
            @Override protected String send(URI uri, String json) throws Exception {
                assertEquals("https://api.huifu.com/v3/trade/payment/jspay", uri.toString());
                JSONObject envelope = JSONObject.parseObject(json);
                assertEquals("isv-1", envelope.getString("sys_id"));
                assertEquals("product-1", envelope.getString("product_id"));
                assertTrue(envelope.get("data") instanceof JSONObject);
                assertTrue(HuifupaySignUtils.verifyResponse(envelope.getJSONObject("data").toJSONString(), envelope.getString("sign"), keys[1]));
                JSONObject data = response("P1", "P", false, false);
                JSONObject result = new JSONObject(); result.put("data", data);
                result.put("sign", HuifupaySignUtils.sign(data.toJSONString(), keys[0]));
                if (tamper) data.put("trans_amt", "0.01");
                return result.toJSONString();
            }
        }
        FakeClient client = new FakeClient();
        assertEquals("P", client.post(config.isv(), HuifupayClient.JSPAY, new JSONObject()).getString("trans_stat"));
        client.tamper = true;
        assertThrows(SecurityException.class, () -> client.post(config.isv(), HuifupayClient.JSPAY, new JSONObject()));
        config.isv().setGatewayUrl("http://api.huifu.com");
        assertThrows(IllegalArgumentException.class, () -> client.post(config.isv(), HuifupayClient.JSPAY, new JSONObject()));
    }
    @Test void identityAmountDatesAndStatusAreChecked() {
        HuifupayConfig config = config(keys);
        assertEquals("20261208", HuifupayKit.date(CREATED));
        assertEquals("1.01", HuifupayKit.amount(101L));
        assertEquals("90071992547409.93", HuifupayKit.amount(9007199254740993L));
        for (String field : new String[]{"huifu_id", "req_seq_id", "req_date", "trans_amt"}) {
            JSONObject data = response("P1", "S", false, false); data.put(field, "wrong");
            assertThrows(RuntimeException.class, () -> HuifupayKit.validate(data, config, "P1", CREATED, 101L, false, false));
        }
        JSONObject data = response("P1", "S", false, false); data.put("trans_amt", "1.011");
        assertThrows(ArithmeticException.class, () -> HuifupayKit.validate(data, config, "P1", CREATED, 101L, false, false));
        assertEquals(ChannelRetMsg.ChannelState.CONFIRM_SUCCESS, HuifupayKit.result(response("P1", "S", false, false)).getChannelState());
        assertEquals(ChannelRetMsg.ChannelState.CONFIRM_FAIL, HuifupayKit.result(response("P1", "F", false, false)).getChannelState());
        assertEquals(ChannelRetMsg.ChannelState.WAITING, HuifupayKit.result(response("P1", "P", false, false)).getChannelState());
        JSONObject incomplete = response("P1", null, false, false);
        assertEquals(ChannelRetMsg.ChannelState.UNKNOWN, HuifupayKit.result(incomplete).getChannelState());
    }
    @Test void factoryAndMaskingIntegrateWithoutMutatingSecrets() {
        HuifupayConfig config = config(keys);
        assertInstanceOf(HuifupayIsvParams.class, IsvParams.factory("huifupay", JSONObject.toJSONString(config.isv())));
        assertInstanceOf(HuifupayIsvsubMchParams.class, IsvsubMchParams.factory("huifupay", JSONObject.toJSONString(config.mch())));
        assertFalse(config.isv().deSenData().contains(keys[0]));
        assertEquals(keys[0], config.isv().getPrivateKey());
        assertFalse(config.isv().toString().contains(keys[0]));
    }
}
