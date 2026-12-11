package com.jeequan.jeepay.pay.channel.huifupay;

import com.alibaba.fastjson.JSONObject;
import com.jeequan.jeepay.core.exception.BizException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HuifupayChannelUserServiceTest {
    @Test void authorizationAndCodeExchangeUseSameHuifuAppCredentials() {
        var config=HuifupayTestSupport.config(new String[]{"not-used-in-oauth","not-used-in-oauth"});
        config.mch().setWxAppId("wx1111111111111111");config.mch().setWxAppSecret("server-only-secret");
        var service=new HuifupayChannelUserService() {
            @Override protected String exchangeCode(String appid,String secret,String code) {
                assertEquals("wx1111111111111111",appid);assertEquals("server-only-secret",secret);assertEquals("wx-code",code);return "huifu-app-openid";
            }
        };
        var context=HuifupayTestSupport.context(config);
        assertTrue(service.buildUserRedirectUrl("https%3A%2F%2Fpay.example%2F",context).contains("appid=wx1111111111111111"));
        var request=new JSONObject();request.put("code","wx-code");
        assertEquals("huifu-app-openid",service.getChannelUserId(request,context));
        var rq=new com.jeequan.jeepay.pay.rqrs.payorder.payway.WxJsapiOrderRQ();rq.setOpenid("huifu-app-openid");
        var payment=HuifupayPaymentService.buildRequest(rq,HuifupayTestSupport.order("WX_JSAPI"),config,"https://pay.example/notify");
        var wx=JSONObject.parseObject(payment.getString("wx_data"));
        assertEquals("wx1111111111111111",wx.getString("sub_appid"));assertEquals("huifu-app-openid",wx.getString("sub_openid"));
        assertFalse(service.buildUserRedirectUrl("callback",context).contains("server-only-secret"));
        assertFalse(config.mch().toString().contains("server-only-secret"));
        config.mch().setWxAppSecret(null);assertThrows(BizException.class,()->service.buildUserRedirectUrl("callback",context));
    }
    @Test void exchangeFailureNeverReturnsNullOrLeaksCredentials() {
        var config=HuifupayTestSupport.config(new String[]{"unused","unused"});config.mch().setWxAppSecret("server-only-secret");
        var service=new HuifupayChannelUserService(){@Override protected String exchangeCode(String a,String s,String c){throw new RuntimeException(s);}};
        var request=new JSONObject();request.put("code","code");
        var error=assertThrows(BizException.class,()->service.getChannelUserId(request,HuifupayTestSupport.context(config)));
        assertFalse(error.getMessage().contains("server-only-secret"));
        request.clear();assertThrows(BizException.class,()->service.getChannelUserId(request,HuifupayTestSupport.context(config)));
    }
}
