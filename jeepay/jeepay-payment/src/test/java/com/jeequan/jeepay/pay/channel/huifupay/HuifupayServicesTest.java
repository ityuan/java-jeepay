package com.jeequan.jeepay.pay.channel.huifupay;

import com.alibaba.fastjson.JSONObject;
import com.jeequan.jeepay.core.constants.CS;
import com.jeequan.jeepay.core.entity.*;
import com.jeequan.jeepay.core.exception.ResponseException;
import com.jeequan.jeepay.pay.channel.IChannelNoticeService;
import com.jeequan.jeepay.pay.channel.IChannelRefundNoticeService;
import com.jeequan.jeepay.pay.model.MchAppConfigContext;
import com.jeequan.jeepay.pay.rqrs.msg.ChannelRetMsg;
import com.jeequan.jeepay.pay.rqrs.payorder.UnifiedOrderRQ;
import com.jeequan.jeepay.pay.rqrs.payorder.UnifiedOrderRS;
import com.jeequan.jeepay.pay.rqrs.payorder.payway.*;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import java.net.SocketTimeoutException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static com.jeequan.jeepay.pay.channel.huifupay.HuifupayTestSupport.*;

class HuifupayServicesTest {
    static String[] keys;
    HuifupayConfig config;
    MchAppConfigContext context;
    HuifupayClient client;
    @BeforeAll static void keysInit() throws Exception { keys = keys(); }
    @BeforeEach void init() { config = config(keys); context = context(config); client = mock(HuifupayClient.class); }

    static UnifiedOrderRQ rq(String way) {
        return switch (way) {
            case CS.PAY_WAY_CODE.WX_JSAPI -> { WxJsapiOrderRQ r = new WxJsapiOrderRQ(); r.setOpenid("openid-1"); r.setIsSubOpenId((byte)1); yield r; }
            case CS.PAY_WAY_CODE.WX_LITE -> { WxLiteOrderRQ r = new WxLiteOrderRQ(); r.setOpenid("openid-mini"); yield r; }
            case CS.PAY_WAY_CODE.WX_BAR -> { WxBarOrderRQ r = new WxBarOrderRQ(); r.setAuthCode("134000000000000000"); yield r; }
            case CS.PAY_WAY_CODE.ALI_BAR -> { AliBarOrderRQ r = new AliBarOrderRQ(); r.setAuthCode("284000000000000000"); yield r; }
            case CS.PAY_WAY_CODE.ALI_JSAPI -> { AliJsapiOrderRQ r = new AliJsapiOrderRQ(); r.setBuyerUserId("2088123456"); yield r; }
            default -> new AliQrOrderRQ();
        };
    }
    HuifupayPaymentService payment() {
        HuifupayPaymentService service = new HuifupayPaymentService() {
            @Override protected String getNotifyUrl(String id) { return "https://callback.test/api/pay/notify/huifupay/"+id; }
        };
        ReflectionTestUtils.setField(service, "client", client); return service;
    }
    @Test void allSixWaysBuildExpectedRequestsAndImmutableProtectedFields() {
        String[] ways = {"WX_JSAPI", "WX_LITE", "WX_BAR", "ALI_JSAPI", "ALI_QR", "ALI_BAR"};
        String[] types = {"T_JSAPI", "T_MINIAPP", null, "A_JSAPI", "A_NATIVE", null};
        for (int i=0; i<ways.length; i++) {
            UnifiedOrderRQ rq = rq(ways[i]); rq.setClientIp("127.0.0.1");
            rq.setChannelExtra("{\"huifu_id\":\"attacker\",\"trans_amt\":\"0.01\",\"notify_url\":\"https://attacker.test\"}");
            PayOrder order = order(ways[i]);
            assertTrue(payment().isSupport(ways[i])); assertNull(payment().preCheck(rq, order));
            JSONObject data = HuifupayPaymentService.buildRequest(rq, order, config, "https://callback.test");
            assertEquals("merchant-1", data.getString("huifu_id")); assertEquals("P1", data.getString("req_seq_id"));
            assertEquals("1.01", data.getString("trans_amt")); assertEquals("20261208", data.getString("req_date"));
            assertEquals("https://callback.test", data.getString("notify_url")); assertEquals(types[i], data.getString("trade_type"));
            if (ways[i].equals("WX_JSAPI") || ways[i].equals("WX_LITE")) {
                JSONObject wx = JSONObject.parseObject(data.getString("wx_data"));
                assertEquals(ways[i].equals("WX_LITE") ? "wx-mini" : "wx-public", wx.getString("sub_appid"));
                assertEquals(rq.getChannelUserId(), wx.getString("sub_openid"));
            }
            if (types[i] == null) assertNotNull(data.getString("auth_code"));
        }
        assertFalse(payment().isSupport("WX_NATIVE")); assertFalse(payment().isSupport(null));
    }
    @Test void paymentReturnsTypedDataAndTimeoutIsUnknown() throws Exception {
        JSONObject data = response("P1", "P", false, false); data.put("qr_code", "https://qr.alipay.com/test");
        when(client.post(any(), eq(HuifupayClient.JSPAY), any())).thenReturn(data);
        AliQrOrderRS qr = (AliQrOrderRS) payment().pay(rq("ALI_QR"), order("ALI_QR"), context);
        assertEquals("https://qr.alipay.com/test", qr.buildPayData());
        assertEquals(CS.PAY_DATA_TYPE.CODE_URL, qr.buildPayDataType());
        assertEquals(ChannelRetMsg.ChannelState.WAITING, qr.getChannelRetMsg().getChannelState());
        when(client.post(any(), anyString(), any())).thenThrow(new SocketTimeoutException());
        UnifiedOrderRS unknown = (UnifiedOrderRS) payment().pay(rq("ALI_QR"), order("ALI_QR"), context);
        assertEquals(ChannelRetMsg.ChannelState.UNKNOWN, unknown.getChannelRetMsg().getChannelState());
        assertTrue(unknown.getChannelRetMsg().isNeedQuery());
    }
    @Test void alreadyPaidResponseDoesNotRequireAnotherPaymentPayload() throws Exception {
        when(client.post(any(), eq(HuifupayClient.JSPAY), any())).thenReturn(response("P1", "S", false, false));
        UnifiedOrderRS result = (UnifiedOrderRS) payment().pay(rq("ALI_QR"), order("ALI_QR"), context);
        assertEquals(ChannelRetMsg.ChannelState.CONFIRM_SUCCESS, result.getChannelRetMsg().getChannelState());
    }
    @Test void jsapiPayInfoUsesJeepayResponseContracts() {
        JSONObject data = new JSONObject(); data.put("pay_info", "{\"tradeNO\":\"ALI-1\"}");
        AliJsapiOrderRS ali = new AliJsapiOrderRS(); HuifupayPaymentService.populatePayData(ali, data);
        assertEquals("ALI-1", ali.getAlipayTradeNo());
        data.put("pay_info", "{\"appId\":\"wx-public\",\"package\":\"prepay_id=1\"}");
        WxJsapiOrderRS wx = new WxJsapiOrderRS(); HuifupayPaymentService.populatePayData(wx, data);
        assertEquals(data.getString("pay_info"), wx.getPayInfo());
        assertThrows(IllegalArgumentException.class, () -> HuifupayPaymentService.populatePayData(new AliQrOrderRS(), data));
    }
    @Test void normalMerchantAndMissingAppIdAreRejectedBeforeCallingUpstream() {
        context.setMchType(CS.MCH_TYPE_NORMAL);
        assertThrows(RuntimeException.class, () -> payment().pay(rq("ALI_QR"), order("ALI_QR"), context));
        config.mch().setWxAppId(null);
        assertThrows(RuntimeException.class, () -> HuifupayPaymentService.buildRequest(rq("WX_JSAPI"), order("WX_JSAPI"), config, "https://callback.test"));
        verifyNoInteractions(client);
    }
    @Test void queryUsesOriginalDateAndRejectsWrongMerchant() throws Exception {
        HuifupayPayOrderQueryService service = new HuifupayPayOrderQueryService(); ReflectionTestUtils.setField(service, "client", client);
        when(client.post(any(), eq(HuifupayClient.QUERY), any())).thenAnswer(inv -> {
            JSONObject request = inv.getArgument(2);
            assertEquals("20261208", request.getString("org_req_date")); assertEquals("P1", request.getString("org_req_seq_id"));
            return response("P1", "S", true, false);
        });
        assertEquals(ChannelRetMsg.ChannelState.CONFIRM_SUCCESS, service.query(order("ALI_QR"), context).getChannelState());
        JSONObject bad = response("P1", "S", true, false); bad.put("huifu_id", "different");
        when(client.post(any(), anyString(), any())).thenReturn(bad);
        assertEquals(ChannelRetMsg.ChannelState.UNKNOWN, service.query(order("ALI_QR"), context).getChannelState());
    }
    MockHttpServletRequest notification(JSONObject data) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(); request.setMethod("POST");
        request.setContentType("application/x-www-form-urlencoded");
        String raw = " \n" + data.toJSONString();
        request.addParameter("resp_data", raw);
        request.addParameter("sign", HuifupayNotificationFixture.signRaw(raw, keys[0]));
        return request;
    }
    @Test void signedNoticesAcknowledgeOnlyMatchingOrderAndRejectTampering() throws Exception {
        HuifupayChannelNoticeService service = new HuifupayChannelNoticeService();
        var type = IChannelNoticeService.NoticeTypeEnum.DO_NOTIFY;
        JSONObject data = response("P1", "S", false, false);
        MockHttpServletRequest request = notification(data);
        var parsed = service.parseParams(request, "P1", type);
        for (int repeat=0; repeat<2; repeat++) {
            ChannelRetMsg ret = service.doNotice(request, parsed.getRight(), order("ALI_QR"), context, type);
            assertEquals("RECV_ORD_ID_P1", ret.getResponseEntity().getBody());
            assertEquals(ChannelRetMsg.ChannelState.CONFIRM_SUCCESS, ret.getChannelState());
        }
        request.setParameter("resp_data", request.getParameter("resp_data").trim());
        var reformatted = service.parseParams(request, "P1", type);
        assertThrows(ResponseException.class, () -> service.doNotice(request, reformatted.getRight(), order("ALI_QR"), context, type));
        assertThrows(ResponseException.class, () -> service.parseParams(request, "other", type));
        for (String field : new String[]{"huifu_id", "trans_amt", "req_date"}) {
            JSONObject wrong = response("P1", "S", false, false); wrong.put(field, "wrong");
            MockHttpServletRequest req = notification(wrong); var pair = service.parseParams(req, "P1", type);
            assertThrows(ResponseException.class, () -> service.doNotice(req, pair.getRight(), order("ALI_QR"), context, type));
        }
        request.setParameter("sign", "invalid"); parsed = service.parseParams(request, "P1", type);
        Object tampered = parsed.getRight();
        assertThrows(ResponseException.class, () -> service.doNotice(request, tampered, order("ALI_QR"), context, type));
    }
    @Test void refundsAndRefundNoticesUseRefundIdAndAmount() throws Exception {
        HuifupayRefundService service = new HuifupayRefundService() {
            @Override protected String getNotifyUrl(String id) { return "https://callback.test/api/refund/notify/huifupay/" + id; }
        };
        ReflectionTestUtils.setField(service, "client", client);
        when(client.post(any(), eq(HuifupayClient.REFUND), any())).thenAnswer(inv -> {
            JSONObject data = inv.getArgument(2); assertEquals("P1", data.getString("org_req_seq_id"));
            assertEquals("R1", data.getString("req_seq_id")); assertEquals("0.50", data.getString("ord_amt"));
            assertEquals("20261208", data.getString("org_req_date")); return response("R1", "P", false, true);
        });
        assertEquals(ChannelRetMsg.ChannelState.WAITING, service.refund(null, refund(), order("ALI_QR"), context).getChannelState());
        when(client.post(any(), eq(HuifupayClient.REFUND_QUERY), any())).thenReturn(response("R1", "S", true, true));
        assertEquals(ChannelRetMsg.ChannelState.CONFIRM_SUCCESS, service.query(refund(), context).getChannelState());
        HuifupayChannelRefundNoticeService notices = new HuifupayChannelRefundNoticeService();
        var type = IChannelRefundNoticeService.NoticeTypeEnum.DO_NOTIFY;
        MockHttpServletRequest request = notification(response("R1", "S", false, true));
        var pair = notices.parseParams(request, "R1", type);
        assertEquals("RECV_ORD_ID_R1", notices.doNotice(request, pair.getRight(), refund(), context, type).getResponseEntity().getBody());
    }
    @Test void closeStatusIsSeparateFromOriginalPaymentStatus() throws Exception {
        HuifupayPayOrderCloseService service = new HuifupayPayOrderCloseService(); ReflectionTestUtils.setField(service, "client", client);
        when(client.post(any(), eq(HuifupayClient.CLOSE), any())).thenAnswer(inv -> {
            JSONObject data = new JSONObject((JSONObject) inv.getArgument(2)); data.put("resp_code", "00000000");
            data.put("trans_stat", "F"); data.put("org_trans_stat", "S"); return data;
        });
        assertEquals(ChannelRetMsg.ChannelState.CONFIRM_FAIL, service.close(order("ALI_QR"), context).getChannelState());
    }
}
