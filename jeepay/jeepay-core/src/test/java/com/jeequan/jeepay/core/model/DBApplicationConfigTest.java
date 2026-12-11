package com.jeequan.jeepay.core.model;

import cn.hutool.core.util.URLUtil;
import com.alibaba.fastjson.JSONObject;
import com.jeequan.jeepay.core.exception.BizException;
import com.jeequan.jeepay.core.utils.JeepayKit;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class DBApplicationConfigTest {
    @Test void independentCashierChangesOnlyFrontendEntryAndOAuthCallback() {
        DBApplicationConfig config=new DBApplicationConfig();config.setPaySiteUrl("https://gateway.example");
        config.setCashierSiteUrl(" https://cashier.07903.cn/// ");
        String entry=config.genUniJsapiPayUrl((byte)1,"P1");
        assertTrue(entry.startsWith("https://cashier.07903.cn/index.html#/hub/"));
        String token=entry.substring(entry.lastIndexOf('/')+1);
        assertEquals("P1",JSONObject.parseObject(JeepayKit.aesDecode(token)).getString("id"));
        assertEquals("https://cashier.07903.cn/index.html?jeepayToken="+token+"&oauthCallback=1",URLUtil.decode(config.genOauth2RedirectUrlEncode(token)));
        assertNull(java.net.URI.create(URLUtil.decode(config.genOauth2RedirectUrlEncode(token))).getFragment());
        assertTrue(config.genScanImgUrl(entry).startsWith("https://gateway.example/api/scan/imgs/"));
        assertTrue(URLUtil.decode(config.genMchChannelUserIdApiOauth2RedirectUrlEncode(new JSONObject())).startsWith("https://gateway.example/api/channelUserId/oauth2Callback/"));
        assertTrue(config.genTransferUserConfirm("wxpay","T1").startsWith("https://gateway.example/api/"));
    }
    @Test void bothEmbeddedDeploymentAndIndependentSubdirectoryAreSupported() {
        DBApplicationConfig config=new DBApplicationConfig();config.setPaySiteUrl("http://localhost:9216/");
        assertEquals("http://localhost:9216/cashier/index.html?jeepayToken=token&oauthCallback=1",URLUtil.decode(config.genOauth2RedirectUrlEncode("token")));
        config.setCashierSiteUrl("https://cashier.example/pay/");
        assertEquals("https://cashier.example/pay/index.html?jeepayToken=token&oauthCallback=1",URLUtil.decode(config.genOauth2RedirectUrlEncode("token")));
        config.setCashierSiteUrl(" ");
        assertTrue(config.genUniJsapiPayUrl((byte)1,"P1").startsWith("http://localhost:9216/cashier/index.html#/hub/"));
    }
    @Test void malformedSitesAreRejectedBeforeSavingOrGeneratingRedirects() {
        for(String value:List.of("cashier.example","//cashier.example","javascript:alert(1)","https://user:pass@cashier.example","https://cashier.example/?token=x","https://cashier.example/#/hub/x","https://cashier.example/index.html","https://cashier.example/a b"))
            assertThrows(BizException.class,()->DBApplicationConfig.normalizeCashierSiteUrl(value),value);
        assertEquals("",DBApplicationConfig.normalizeCashierSiteUrl(null));
        assertEquals("https://cashier.example",JSONObject.parseObject("{\"cashierSiteUrl\":\"https://cashier.example/\"}",DBApplicationConfig.class).getCashierSiteUrl());
    }
}
