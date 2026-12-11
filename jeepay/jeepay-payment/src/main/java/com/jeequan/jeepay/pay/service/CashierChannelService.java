package com.jeequan.jeepay.pay.service;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.constants.CS;
import com.jeequan.jeepay.core.entity.MchPayPassage;
import com.jeequan.jeepay.core.exception.BizException;
import com.jeequan.jeepay.pay.channel.IChannelUserService;
import com.jeequan.jeepay.pay.model.MchAppConfigContext;
import com.jeequan.jeepay.service.impl.MchPayPassageService;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.web.util.UriComponentsBuilder;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** 授权凭据绑定收银台 token、支付方式、实际通道和公众号，拒绝路由变化后复用旧 OpenID。 */
@Service
public class CashierChannelService {
    private final MchPayPassageService passages;
    private final ApplicationContext beans;
    private final StringRedisTemplate redis;
    public CashierChannelService(MchPayPassageService passages,ApplicationContext beans,@Qualifier("defaultStringRedisTemplate") StringRedisTemplate redis) {this.passages=passages;this.beans=beans;this.redis=redis;}
    public record Identity(String openid,String ifCode) {}
    private record Route(String ifCode,String oauthAppId,IChannelUserService service) {}
    private Route route(String way,MchAppConfigContext context) {
        if(!Set.of(CS.PAY_WAY_CODE.WX_JSAPI,CS.PAY_WAY_CODE.ALI_JSAPI).contains(way))throw new BizException("收银台不支持该支付方式");
        MchPayPassage passage=passages.findMchPayPassage(context.getMchNo(),context.getAppId(),way);
        if(passage==null)throw new BizException("商户应用未启用该支付方式");
        if(CS.IF_CODE.HUIFUPAY.equals(passage.getIfCode())&&!CS.PAY_WAY_CODE.WX_JSAPI.equals(way))throw new BizException("汇付斗拱收银台暂仅支持微信公众号授权");
        IChannelUserService service;
        try {service=beans.getBean(passage.getIfCode()+"ChannelUserService",IChannelUserService.class);}
        catch(org.springframework.beans.BeansException e){throw new BizException("当前支付通道尚未对接收银台用户授权");}
        String url=service.buildUserRedirectUrl("https%3A%2F%2Fcallback.invalid%2F",context),appId=null;
        String query=URI.create(url).getRawQuery();
        if(query!=null)for(String item:query.split("&")) {
            String[] pair=item.split("=",2);
            if(Set.of("appid","app_id").contains(pair[0])&&pair.length==2)appId=URLDecoder.decode(pair[1],StandardCharsets.UTF_8);
        }
        if(appId==null||appId.isBlank())throw new BizException("渠道授权缺少 AppID 配置");
        return new Route(passage.getIfCode(),appId,service);
    }
    public String redirect(String token,String way,String callback,MchAppConfigContext context) {
        Route route=route(way,context);JSONObject data=claims(token,way,context,route,"state");
        String state=UUID.randomUUID().toString().replace("-","");
        redis.opsForValue().set("cashier:oauth:state:"+state,seal(data,context),java.time.Duration.ofMinutes(20));
        return UriComponentsBuilder.fromUriString(route.service.buildUserRedirectUrl(callback,context)).replaceQueryParam("state",state).build(true).toUriString();
    }
    public JSONObject exchange(String token,String way,JSONObject request,MchAppConfigContext context) {
        Route route=route(way,context);String state=request.getString("state");
        if(state==null||!state.matches("[a-f0-9]{32}"))throw new BizException("授权 state 无效，请重新扫码");
        String key="cashier:oauth:state:"+state,proof=redis.opsForValue().get(key);
        verify(proof,token,way,context,route,"state");
        String consumed=redis.execute(new DefaultRedisScript<>("local v=redis.call('GET',KEYS[1]);redis.call('DEL',KEYS[1]);return v",String.class),List.of(key));
        if(!Objects.equals(proof,consumed))throw new BizException("授权回调已处理，请重新扫码");
        String openid=route.service.getChannelUserId(request,context);
        if(openid==null||openid.isBlank())throw new BizException("未取得渠道用户标识，请重新扫码授权");
        JSONObject data=claims(token,way,context,route,"identity");data.put("openid",openid);
        JSONObject result=new JSONObject();result.put("channelUserId",openid);result.put("authToken",seal(data,context));return result;
    }
    public Identity identity(String token,String way,String proof,MchAppConfigContext context) {
        Route route=route(way,context);JSONObject data=verify(proof,token,way,context,route,"identity");
        String openid=data.getString("openid");if(openid==null||openid.isBlank())throw new BizException("请重新扫码授权");
        return new Identity(openid,route.ifCode);
    }
    private JSONObject claims(String token,String way,MchAppConfigContext context,Route route,String purpose) {
        JSONObject data=new JSONObject();data.put("token",digest(token));data.put("way",way);data.put("app",context.getAppId());
        data.put("ifCode",route.ifCode);data.put("oauthAppId",route.oauthAppId);data.put("purpose",purpose);
        data.put("expires",System.currentTimeMillis()+20*60*1000L);return data;
    }
    private JSONObject verify(String proof,String token,String way,MchAppConfigContext context,Route route,String purpose) {
        try {
            if(proof==null||proof.length()>8192)throw new IllegalArgumentException();
            String[] parts=proof.split("\\.",-1);if(parts.length!=2)throw new IllegalArgumentException();
            if(!MessageDigest.isEqual(mac(parts[0],context),Base64.getUrlDecoder().decode(parts[1])))throw new IllegalArgumentException();
            JSONObject data=JSON.parseObject(new String(Base64.getUrlDecoder().decode(parts[0]),StandardCharsets.UTF_8));
            if(!Objects.equals(data.getString("token"),digest(token))||!Objects.equals(data.getString("way"),way)
                    ||!Objects.equals(data.getString("app"),context.getAppId())||!Objects.equals(data.getString("ifCode"),route.ifCode)
                    ||!Objects.equals(data.getString("oauthAppId"),route.oauthAppId)||!purpose.equals(data.getString("purpose"))
                    ||data.getLongValue("expires")<System.currentTimeMillis())throw new IllegalArgumentException();
            return data;
        }catch(Exception e){throw new BizException("支付通道、公众号配置已变化或授权已失效，请重新扫码授权");}
    }
    private String seal(JSONObject data,MchAppConfigContext context) {
        String payload=Base64.getUrlEncoder().withoutPadding().encodeToString(data.toJSONString().getBytes(StandardCharsets.UTF_8));
        return payload+"."+Base64.getUrlEncoder().withoutPadding().encodeToString(mac(payload,context));
    }
    private byte[] mac(String text,MchAppConfigContext context) {
        try {
            String secret=context.getMchApp().getAppSecret();if(secret==null||secret.isBlank())throw new IllegalArgumentException();
            Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            return mac.doFinal(("jeepay.cashier.oauth.v1:"+text).getBytes(StandardCharsets.UTF_8));
        }catch(Exception e){throw new BizException("收银台授权配置不可用");}
    }
    private String digest(String token) {
        try {return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));}
        catch(Exception e){throw new IllegalStateException(e);}
    }
}
