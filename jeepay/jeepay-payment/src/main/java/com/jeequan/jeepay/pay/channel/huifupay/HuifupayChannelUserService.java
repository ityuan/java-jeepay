package com.jeequan.jeepay.pay.channel.huifupay;

import com.alibaba.fastjson.JSONObject;
import com.jeequan.jeepay.core.constants.CS;
import com.jeequan.jeepay.core.exception.BizException;
import com.jeequan.jeepay.pay.channel.IChannelUserService;
import com.jeequan.jeepay.pay.model.MchAppConfigContext;
import me.chanjar.weixin.mp.api.impl.WxMpServiceImpl;
import me.chanjar.weixin.mp.config.impl.WxMpDefaultConfigImpl;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

/** 斗拱自有收银台使用应用所配置公众号授权，不借用微信官方通道的公众号。 */
@Service
public class HuifupayChannelUserService implements IChannelUserService {
    @Override public String getIfCode() { return CS.IF_CODE.HUIFUPAY; }
    private HuifupayConfig config(MchAppConfigContext context) {
        HuifupayConfig config=HuifupayConfig.from(context);
        if(StringUtils.isAnyBlank(config.mch().getWxAppId(),config.mch().getWxAppSecret()))
            throw new BizException("请在应用的汇付斗拱参数中配置同一公众号的 wxAppId 和 wxAppSecret；汇付自有公众号需使用其授权代理或托管支付");
        return config;
    }
    @Override public String buildUserRedirectUrl(String callbackUrlEncode,MchAppConfigContext context) {
        return "https://open.weixin.qq.com/connect/oauth2/authorize?appid="+config(context).mch().getWxAppId()
                +"&redirect_uri="+callbackUrlEncode+"&response_type=code&scope=snsapi_base&state=#wechat_redirect";
    }
    @Override public String getChannelUserId(JSONObject request,MchAppConfigContext context) {
        HuifupayConfig config=config(context);String code=request.getString("code");
        if(StringUtils.isBlank(code))throw new BizException("微信授权 code 为空，请重新扫码授权");
        try {
            String openid=exchangeCode(config.mch().getWxAppId(),config.mch().getWxAppSecret(),code);
            if(StringUtils.isBlank(openid))throw new IllegalStateException();
            return openid;
        } catch(Exception failure) {
            throw new BizException("微信网页授权失败，请核对公众号 AppID、AppSecret 和网页授权域名，并重新扫码");
        }
    }
    protected String exchangeCode(String appId,String secret,String code) throws Exception {
        var storage=new WxMpDefaultConfigImpl();storage.setAppId(appId);storage.setSecret(secret);
        var service=new WxMpServiceImpl();service.setWxMpConfigStorage(storage);
        return service.getOAuth2Service().getAccessToken(code).getOpenId();
    }
}
