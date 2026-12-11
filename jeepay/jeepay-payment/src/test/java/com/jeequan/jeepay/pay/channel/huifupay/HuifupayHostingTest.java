package com.jeequan.jeepay.pay.channel.huifupay;

import com.alibaba.fastjson.JSONObject;
import com.jeequan.jeepay.core.constants.CS;
import com.jeequan.jeepay.core.entity.PayOrder;
import com.jeequan.jeepay.pay.rqrs.msg.ChannelRetMsg;
import com.jeequan.jeepay.pay.rqrs.payorder.*;
import com.jeequan.jeepay.pay.rqrs.payorder.payway.*;
import org.junit.jupiter.api.*;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static com.jeequan.jeepay.pay.channel.huifupay.HuifupayTestSupport.*;

class HuifupayHostingTest {
    HuifupayConfig config; PayOrder order; HuifuCashierOrderRQ rq;
    @BeforeEach void setup() throws Exception {
        config=config(keys());config.isv().setHostingProjectId("PROJECT_TEST");
        order=order(CS.PAY_WAY_CODE.HUIFU_CASHIER);rq=new HuifuCashierOrderRQ();rq.setWayCode(CS.PAY_WAY_CODE.HUIFU_CASHIER);
    }
    JSONObject pre() {
        JSONObject r=new JSONObject();r.put("resp_code","00000000");r.put("req_seq_id",order.getPayOrderId());
        r.put("req_date",HuifupayKit.date(order.getCreatedAt()));r.put("huifu_id",config.mch().getHuifuId());
        r.put("pre_order_id","HOSTED-1");r.put("jump_url","https://api.huifu.com/hostingh5/?jump_id=HOSTED-1");return r;
    }
    @Test void protectsProjectMerchantAndAmountFromExtra() {
        UnifiedOrderRQ u=new UnifiedOrderRQ();u.setWayCode(CS.PAY_WAY_CODE.HUIFU_CASHIER);assertInstanceOf(HuifuCashierOrderRQ.class,u.buildBizRQ());
        rq.setChannelExtra("{\"requestType\":\"P\",\"transType\":\"T_JSAPI,A_JSAPI\",\"huifu_id\":\"attacker\",\"trans_amt\":\"0.01\",\"hosting_data\":{\"project_id\":\"other\"}}");
        JSONObject d=HuifupayHosting.preorder(rq,order,config,"https://notify.test");
        assertEquals(config.mch().getHuifuId(),d.getString("huifu_id"));assertEquals(HuifupayKit.amount(order.getAmount()),d.getString("trans_amt"));
        assertEquals("PROJECT_TEST",d.getJSONObject("hosting_data").getString("project_id"));assertEquals("P",d.getJSONObject("hosting_data").getString("request_type"));
        assertEquals("https://notify.test",d.getString("notify_url"));assertFalse(d.containsKey("wx_data"));assertFalse(d.containsKey("alipay_data"));
    }
    @Test void rejectsMissingProjectUnsupportedTypesAndUnsafeUrl() {
        config.isv().setHostingProjectId(null);assertThrows(RuntimeException.class,()->HuifupayHosting.preorder(rq,order,config,"https://notify.test"));
        config.isv().setHostingProjectId("PROJECT_TEST");rq.setChannelExtra("{\"transType\":\"INVALID\"}");
        assertThrows(RuntimeException.class,()->HuifupayHosting.preorder(rq,order,config,"https://notify.test"));
        JSONObject r=pre();r.put("jump_url","javascript:alert(1)");assertThrows(RuntimeException.class,()->HuifupayHosting.jumpUrl(r));
        r.put("req_seq_id","other");assertThrows(SecurityException.class,()->HuifupayHosting.validatePreorder(r,config,order));
    }
    @Test void preorderIsWaitingNotPaid() throws Exception {
        HuifupayClient client=mock(HuifupayClient.class);when(client.post(any(),eq(HuifupayClient.HOSTING_PREORDER),any())).thenReturn(pre());
        HuifupayPaymentService service=new HuifupayPaymentService(){@Override protected String getNotifyUrl(String id){return "https://notify.test/"+id;}};
        ReflectionTestUtils.setField(service,"client",client);
        HuifuCashierOrderRS rs=(HuifuCashierOrderRS)service.pay(rq,order,context(config));
        assertEquals(ChannelRetMsg.ChannelState.WAITING,rs.getChannelRetMsg().getChannelState());
        assertEquals("HOSTED-1",rs.getChannelRetMsg().getChannelOrderId());assertEquals(CS.PAY_DATA_TYPE.PAY_URL,rs.buildPayDataType());
        assertTrue(rs.buildPayData().startsWith("https://api.huifu.com/hostingh5/"));verify(client).post(any(),eq(HuifupayClient.HOSTING_PREORDER),any());
    }
    JSONObject queryResult(String state) {
        JSONObject r=pre();r.remove("req_seq_id");r.remove("req_date");r.put("org_req_seq_id",order.getPayOrderId());
        r.put("org_req_date",HuifupayKit.date(order.getCreatedAt()));r.put("trans_amt",HuifupayKit.amount(order.getAmount()));r.put("order_stat",state);return r;
    }
    @Test void queryUsesBusinessStateAndChecksAmount() {
        assertEquals(ChannelRetMsg.ChannelState.WAITING,HuifupayHosting.queried(queryResult("2"),config,order).getChannelState());
        assertEquals(ChannelRetMsg.ChannelState.CONFIRM_SUCCESS,HuifupayHosting.queried(queryResult("1"),config,order).getChannelState());
        assertEquals(ChannelRetMsg.ChannelState.CONFIRM_FAIL,HuifupayHosting.queried(queryResult("5"),config,order).getChannelState());
        JSONObject r=queryResult("1");r.put("trans_amt","0.01");assertThrows(SecurityException.class,()->HuifupayHosting.queried(r,config,order));
        JSONObject c=queryResult("1");c.put("trans_stat","F");assertEquals(ChannelRetMsg.ChannelState.UNKNOWN,HuifupayHosting.queried(c,config,order).getChannelState());
    }
    @Test void closeResponseCodeAloneIsNotClosed() {
        JSONObject q=new JSONObject();q.put("huifu_id","merchant-1");q.put("org_req_seq_id","P1");q.put("org_req_date","20261208");HuifupayHosting.addRequest(q);
        JSONObject r=new JSONObject(q);r.put("resp_code","00000000");r.put("close_stat","P");
        assertEquals(ChannelRetMsg.ChannelState.UNKNOWN,HuifupayHosting.closed(r,q).getChannelState());r.put("close_stat","S");r.put("org_trans_stat","P");
        assertEquals(ChannelRetMsg.ChannelState.CONFIRM_SUCCESS,HuifupayHosting.closed(r,q).getChannelState());r.put("org_trans_stat","S");
        assertEquals(ChannelRetMsg.ChannelState.UNKNOWN,HuifupayHosting.closed(r,q).getChannelState());
    }
    @Test void hostedQueryAndRefundRouteToTheirOwnEndpoints() throws Exception {
        HuifupayClient client=mock(HuifupayClient.class);
        when(client.post(any(),eq(HuifupayClient.HOSTING_QUERY),any())).thenAnswer(call->{
            JSONObject q=call.getArgument(2);JSONObject r=queryResult("1");
            r.put("req_seq_id",q.getString("req_seq_id"));r.put("req_date",q.getString("req_date"));return r;
        });
        var query=new HuifupayPayOrderQueryService();ReflectionTestUtils.setField(query,"client",client);
        assertEquals(ChannelRetMsg.ChannelState.CONFIRM_SUCCESS,query.query(order,context(config)).getChannelState());
        var refund=refund();refund.setWayCode(CS.PAY_WAY_CODE.HUIFU_CASHIER);
        var refunds=new HuifupayRefundService(){@Override protected String getNotifyUrl(String id){return "https://notify.test/refund/"+id;}};
        ReflectionTestUtils.setField(refunds,"client",client);
        when(client.post(any(),eq(HuifupayClient.HOSTING_REFUND),any())).thenReturn(response("R1","P",false,true));
        var refundRq=new com.jeequan.jeepay.pay.rqrs.refund.RefundOrderRQ();refundRq.setClientIp("192.0.2.1");
        assertEquals(ChannelRetMsg.ChannelState.WAITING,refunds.refund(refundRq,refund,order,context(config)).getChannelState());
        when(client.post(any(),eq(HuifupayClient.HOSTING_REFUND_QUERY),any())).thenAnswer(call->{
            JSONObject q=call.getArgument(2);JSONObject r=response("R1","S",true,true);
            r.put("req_seq_id",q.getString("req_seq_id"));r.put("req_date",q.getString("req_date"));return r;
        });
        assertEquals(ChannelRetMsg.ChannelState.CONFIRM_SUCCESS,refunds.query(refund,context(config)).getChannelState());
        verify(client).post(any(),eq(HuifupayClient.HOSTING_REFUND),argThat(d->"P1".equals(d.getString("org_req_seq_id"))&&"0.50".equals(d.getString("ord_amt"))));
    }
    @Test void hostingNoticeStillRequiresSignatureOrderAndAmount() throws Exception {
        var service=new HuifupayChannelNoticeService();
        var type=com.jeequan.jeepay.pay.channel.AbstractChannelNoticeService.NoticeTypeEnum.DO_NOTIFY;
        JSONObject data=response("P1","S",false,false);
        String raw=data.toJSONString();
        var request=new org.springframework.mock.web.MockHttpServletRequest();request.setMethod("POST");
        request.setParameter("resp_data",raw);request.setParameter("sign",HuifupayNotificationFixture.signRaw(raw,config.isv().getPrivateKey()));
        var pair=service.parseParams(request,"P1",type);
        assertEquals(ChannelRetMsg.ChannelState.CONFIRM_SUCCESS,service.doNotice(request,pair.getRight(),order,context(config),type).getChannelState());
        request.setParameter("sign","invalid");var bad=service.parseParams(request,"P1",type);
        assertThrows(RuntimeException.class,()->service.doNotice(request,bad.getRight(),order,context(config),type));
    }

    @Test void imageResponseUsesExistingQrImageEndpointAndExplicitRejectionIsFailed() throws Exception {
        HuifupayClient client=mock(HuifupayClient.class);when(client.post(any(),eq(HuifupayClient.HOSTING_PREORDER),any())).thenReturn(pre());
        var service=new HuifupayPaymentService(){@Override protected String getNotifyUrl(String id){return "https://notify.test/"+id;}};
        ReflectionTestUtils.setField(service,"client",client);
        var sys=mock(com.jeequan.jeepay.service.impl.SysConfigService.class);
        var db=new com.jeequan.jeepay.core.model.DBApplicationConfig();db.setPaySiteUrl("https://gateway.test");
        when(sys.getDBApplicationConfig()).thenReturn(db);ReflectionTestUtils.setField(service,"sysConfigService",sys);
        rq.setPayDataType(CS.PAY_DATA_TYPE.CODE_IMG_URL);
        var rs=(HuifuCashierOrderRS)service.pay(rq,order,context(config));
        assertEquals(CS.PAY_DATA_TYPE.CODE_IMG_URL,rs.buildPayDataType());assertTrue(rs.buildPayData().startsWith("https://gateway.test/"));
        JSONObject failed=pre();failed.put("resp_code","10000000");failed.put("resp_desc","项目号无效");
        when(client.post(any(),eq(HuifupayClient.HOSTING_PREORDER),any())).thenReturn(failed);
        rs=(HuifuCashierOrderRS)service.pay(rq,order,context(config));assertEquals(ChannelRetMsg.ChannelState.CONFIRM_FAIL,rs.getChannelRetMsg().getChannelState());
        assertEquals("项目号无效",rs.getChannelRetMsg().getChannelErrMsg());
    }

    @Test void signedHostedRefundNoticeUsesSubResponseCodeAndKeepsRawSignatureBinding() throws Exception {
        var notices=new HuifupayChannelRefundNoticeService();
        var type=com.jeequan.jeepay.pay.channel.IChannelRefundNoticeService.NoticeTypeEnum.DO_NOTIFY;
        var refund=refund();refund.setWayCode(CS.PAY_WAY_CODE.HUIFU_CASHIER);
        JSONObject data=response("R1","S",false,true);
        data.remove("resp_code");data.remove("resp_desc");data.put("sub_resp_code","00000000");data.put("sub_resp_desc","交易成功");data.put("trans_type","TRANS_REFUND");
        String channelId="0150faultGR261211141918P196ac136aa400000";data.put("hf_seq_id",channelId);
        String raw=data.toJSONString();var req=new org.springframework.mock.web.MockHttpServletRequest();
        req.setParameter("resp_data",raw);req.setParameter("sign",HuifupayNotificationFixture.signRaw(raw,config.isv().getPrivateKey()));
        var parsed=notices.parseParams(req,"R1",type);
        var result=notices.doNotice(req,parsed.getRight(),refund,context(config),type);
        assertEquals(ChannelRetMsg.ChannelState.CONFIRM_SUCCESS,result.getChannelState());assertEquals(channelId,result.getChannelOrderId());
        assertEquals(raw,result.getChannelOriginResponse());assertFalse(data.containsKey("resp_code"));
        req.setParameter("resp_data",raw.replace("0.50","0.51"));var tampered=notices.parseParams(req,"R1",type);
        assertThrows(RuntimeException.class,()->notices.doNotice(req,tampered.getRight(),refund,context(config),type));
        data.put("resp_code","90000000");assertThrows(SecurityException.class,()->HuifupayHosting.refundNotice(data));
    }

}
