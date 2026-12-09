package com.jeequan.jeepay.pay.applyment;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.model.applyment.HuifupayWechatConfig;
import com.jeequan.jeepay.core.exception.BizException;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class HuifupayWechatConfigTest {
    @Test void plansGroupByFeeTypeAndBankAndDoNotSendUnselectedProducts() {
        JSONObject payload=new JSONObject(),business=new JSONObject(),config=new JSONObject();
        payload.put("business",business);payload.put("wxMerchantConfig",config);
        config.put("wx_woa_app_id","wx1111111111111111");config.put("wx_woa_path","https://merchant.example/pay/");config.put("wx_applet_app_id","wx2222222222222222");config.put("wx_applet_secret","private");
        business.put("wx_conf_list","[{\"pay_scene\":\"2\"},{\"pay_scene\":\"3\"},{\"pay_scene\":\"4\",\"pay_channel_id\":\"OTHER\"}]");
        var plans=HuifupayWechatConfig.plan(payload,true);assertEquals(2,plans.size());
        assertEquals("02",plans.get(0).getString("fee_type"));assertTrue(plans.get(0).containsKey("wx_applet_app_id"));
        assertEquals("01",plans.get(1).getString("fee_type"));assertEquals("OTHER",plans.get(1).getString("bank_channel_no"));assertFalse(plans.get(1).containsKey("wx_applet_secret"));
        config.put("bank_channel_no","DIFFERENT");assertThrows(BizException.class,()->HuifupayWechatConfig.plan(payload,true));config.remove("bank_channel_no");
        payload.remove("wxMerchantConfig");assertTrue(HuifupayWechatConfig.plan(payload,true).isEmpty());
    }
    @Test void validatesScenesAndConfigurationBeforeCreatingRemoteTasks() {
        for(String scene:List.of("2","3","4","5"))HuifupayWechatConfig.validateScenes(JSON.parseObject("{\"wx_conf_list\":\"[{\\\"pay_scene\\\":\\\""+scene+"\\\"}]\"}"));
        assertThrows(BizException.class,()->HuifupayWechatConfig.validateScenes(JSON.parseObject("{\"wx_conf_list\":\"[{\\\"pay_scene\\\":\\\"1\\\"}]\"}")));
        assertThrows(BizException.class,()->HuifupayWechatConfig.validateScenes(JSON.parseObject("{\"ali_conf_list\":\"[{\\\"pay_scene\\\":\\\"3\\\"}]\"}")));
        assertThrows(BizException.class,()->HuifupayWechatConfig.normalize(JSON.parseObject("{\"fee_type\":\"01\"}")));
        assertThrows(BizException.class,()->HuifupayWechatConfig.normalize(JSON.parseObject("{\"wx_woa_app_id\":\"invalid\"}")));
        assertThrows(BizException.class,()->HuifupayWechatConfig.normalize(JSON.parseObject("{\"wx_woa_path\":\"https://merchant.example/pay?token=x\"}")));
        assertThrows(BizException.class,()->HuifupayWechatConfig.plan(JSON.parseObject("{\"business\":{\"wx_conf_list\":\"[{\\\"pay_scene\\\":\\\"2\\\"}]\"},\"wxMerchantConfig\":{}}"),true));
    }
    @Test void responseFailureMustMatchRequestedConfigAndCannotBeTreatedAsSuccess() {
        JSONObject expected=JSON.parseObject("{\"fee_type\":\"01\",\"wx_applet_app_id\":\"wx1111111111111111\",\"bank_channel_no\":\"BANK-A\"}");
        JSONObject response=JSON.parseObject("{\"resp_code\":\"00000000\",\"atu_config_bo_fail_list\":\"[{\\\"fee_type\\\":\\\"01\\\",\\\"bank_channel_no\\\":\\\"BANK-A\\\",\\\"wx_applet_app_id\\\":\\\"wx1111111111111111\\\",\\\"business_desc\\\":\\\"invalid subject\\\"}]\"}");
        assertFalse(HuifupayWechatConfig.verified(expected,response));assertNotNull(HuifupayWechatConfig.failure(expected,response));
        expected.put("bank_channel_no","BANK-B");assertNull(HuifupayWechatConfig.failure(expected,response));
    }
}
