package com.jeequan.jeepay.pay.service;

import com.alibaba.fastjson.JSONObject;
import com.jeequan.jeepay.core.entity.*;
import com.jeequan.jeepay.core.exception.BizException;
import com.jeequan.jeepay.pay.channel.IChannelUserService;
import com.jeequan.jeepay.pay.model.MchAppConfigContext;
import com.jeequan.jeepay.service.impl.MchPayPassageService;
import org.junit.jupiter.api.*;
import org.springframework.context.ApplicationContext;
import org.springframework.data.redis.core.*;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import java.net.URI;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class CashierChannelServiceTest {
    MchPayPassageService passages;ApplicationContext beans;StringRedisTemplate redis;
    CashierChannelService service;MchAppConfigContext context;IChannelUserService provider;
    AtomicReference<String> selected=new AtomicReference<>("huifupay"),appid=new AtomicReference<>("wx1111111111111111");
    Map<String,String> cache=new HashMap<>();
    @BeforeEach void setup() {
        passages=mock(MchPayPassageService.class);beans=mock(ApplicationContext.class);redis=mock(StringRedisTemplate.class);
        ValueOperations<String,String> values=mock(ValueOperations.class);when(redis.opsForValue()).thenReturn(values);
        doAnswer(i->{cache.put(i.getArgument(0),i.getArgument(1));return null;}).when(values).set(anyString(),anyString(),any(Duration.class));
        when(values.get(anyString())).thenAnswer(i->cache.get(i.getArgument(0)));
        when(redis.execute(any(DefaultRedisScript.class),anyList())).thenAnswer(i->cache.remove(((List<String>)i.getArgument(1)).get(0)));
        when(passages.findMchPayPassage(eq("M1"),eq("APP1"),eq("WX_JSAPI"))).thenAnswer(i->{if(selected.get()==null)return null;var p=new MchPayPassage();p.setIfCode(selected.get());return p;});
        provider=mock(IChannelUserService.class);
        when(provider.buildUserRedirectUrl(anyString(),any())).thenAnswer(i->"https://open.weixin.qq.com/connect/oauth2/authorize?appid="+appid.get()+"&redirect_uri="+i.getArgument(0)+"&state=#wechat_redirect");
        when(provider.getChannelUserId(any(),any())).thenReturn("openid-for-this-app");
        when(beans.getBean("huifupayChannelUserService",IChannelUserService.class)).thenReturn(provider);
        when(beans.getBean("wxpayChannelUserService",IChannelUserService.class)).thenReturn(provider);
        context=new MchAppConfigContext();context.setMchNo("M1");context.setAppId("APP1");var app=new MchApp();app.setAppSecret("server-only-test-key");context.setMchApp(app);
        service=new CashierChannelService(passages,beans,redis);
    }
    JSONObject callback(String token) {
        String url=service.redirect(token,"WX_JSAPI","https%3A%2F%2Fpay.example%2F",context);
        String state=Arrays.stream(URI.create(url).getRawQuery().split("&")).filter(s->s.startsWith("state=")).findFirst().orElseThrow().substring(6);
        assertEquals(32,state.length());var request=new JSONObject();request.put("state",state);request.put("code","one-time-code");return request;
    }
    @Test void actualPassageIsUsedAndProofPinsTokenChannelAndAppId() {
        JSONObject request=callback("ORDER1");JSONObject response=service.exchange("ORDER1","WX_JSAPI",request,context);
        verify(beans,atLeastOnce()).getBean("huifupayChannelUserService",IChannelUserService.class);
        verify(beans,never()).getBean("wxpayChannelUserService",IChannelUserService.class);
        String proof=response.getString("authToken");
        assertEquals("openid-for-this-app",service.identity("ORDER1","WX_JSAPI",proof,context).openid());
        assertEquals("huifupay",service.identity("ORDER1","WX_JSAPI",proof,context).ifCode());
        assertThrows(BizException.class,()->service.identity("ORDER2","WX_JSAPI",proof,context));
        assertThrows(BizException.class,()->service.identity("ORDER1","WX_JSAPI",proof+"x",context));
        selected.set("wxpay");assertThrows(BizException.class,()->service.identity("ORDER1","WX_JSAPI",proof,context));
        selected.set("huifupay");appid.set("wx2222222222222222");assertThrows(BizException.class,()->service.identity("ORDER1","WX_JSAPI",proof,context));
        assertThrows(BizException.class,()->service.exchange("ORDER1","WX_JSAPI",request,context));
    }
    @Test void stateIsOneTimeAndBoundToOrderBeforeExchangingCode() {
        JSONObject request=callback("ORDER1");
        assertThrows(BizException.class,()->service.exchange("ORDER2","WX_JSAPI",request,context));
        verify(provider,never()).getChannelUserId(any(),any());
        service.exchange("ORDER1","WX_JSAPI",request,context);
        assertThrows(BizException.class,()->service.exchange("ORDER1","WX_JSAPI",request,context));
        verify(provider,times(1)).getChannelUserId(any(),any());
    }
    @Test void changedAppOrDisabledPassageCannotExchangeExistingCode() {
        JSONObject request=callback("ORDER1");appid.set("wx2222222222222222");
        assertThrows(BizException.class,()->service.exchange("ORDER1","WX_JSAPI",request,context));
        verify(provider,never()).getChannelUserId(any(),any());
        selected.set(null);assertThrows(BizException.class,()->callback("ORDER1"));
    }
}
