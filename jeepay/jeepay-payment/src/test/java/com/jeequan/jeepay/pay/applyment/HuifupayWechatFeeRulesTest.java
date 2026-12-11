package com.jeequan.jeepay.pay.applyment;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.exception.BizException;
import com.jeequan.jeepay.core.model.applyment.HuifupayWechatFeeRules;
import org.junit.jupiter.api.Test;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

class HuifupayWechatFeeRulesTest {
    JSONObject business(String entries){JSONObject value=new JSONObject();value.put("wx_conf_list",entries);return value;}
    final JSONObject enterprise=JSON.parseObject("{\"ent_type\":\"3\"}");
    @Test void enterpriseMaySubmitPlatformReviewWithoutCidButCannotConfirmChannelSubmission() {
        JSONObject data=business("[{\"pay_scene\":\"4\",\"mcc\":\"5734\",\"fee_rate\":\"0.70\"}]");
        assertDoesNotThrow(()->HuifupayWechatFeeRules.normalize(data,enterprise,"ENT",false));
        assertTrue(assertThrows(BizException.class,()->HuifupayWechatFeeRules.normalize(data,enterprise,"ENT",true)).getMessage().contains("微信费率规则号"));
        JSONObject value=JSON.parseArray(data.getString("wx_conf_list")).getJSONObject(0);value.put("fee_rule_id","756");value.put("wx_real_name_info","{\"contact_type\":\"LEGAL\"}");data.put("wx_conf_list",new JSONArray(java.util.List.of(value)).toJSONString());
        JSONObject outgoing=JSON.parseArray(HuifupayWechatFeeRules.normalize(data,enterprise,"ENT",true).getString("wx_conf_list")).getJSONObject(0);
        assertEquals("756",outgoing.getString("fee_rule_id"));assertEquals("0.70",outgoing.getString("fee_rate"));assertFalse(outgoing.containsKey("mcc"));assertEquals(value.getString("wx_real_name_info"),outgoing.getString("wx_real_name_info"));assertTrue(data.getString("wx_conf_list").contains("5734"));
    }
    @Test void invalidUnknownSubjectAndWrongSceneRulesAreRejected() {
        for(String code:java.util.List.of("758","761","999")) {
            JSONObject data=business("[{\"pay_scene\":\"4\",\"fee_rule_id\":\""+code+"\"}]");
            assertThrows(BizException.class,()->HuifupayWechatFeeRules.normalize(data,enterprise,"ENT",true));
        }
        JSONObject multiple=business("[{\"pay_scene\":\"2\",\"fee_rule_id\":\"758\"},{\"pay_scene\":\"4\",\"fee_rule_id\":\"756\"}]");
        assertEquals(2,JSON.parseArray(HuifupayWechatFeeRules.normalize(multiple,enterprise,"ENT",true).getString("wx_conf_list")).size());
    }
    @Test void IndividualBusinessesAndPersonalMerchantsStillRequireMccAndDoNotGetAnAutomaticCid() {
        JSONObject data=business("[{\"pay_scene\":\"2\",\"mcc\":\"5411\"}]");
        for(String type:java.util.List.of("ENT","INDV")) {
            JSONObject normalized=HuifupayWechatFeeRules.normalize(data,JSON.parseObject("{\"ent_type\":\"5\"}"),type,true);
            assertFalse(JSON.parseArray(normalized.getString("wx_conf_list")).getJSONObject(0).containsKey("fee_rule_id"));
        }
        assertThrows(BizException.class,()->HuifupayWechatFeeRules.normalize(business("[{\"pay_scene\":\"2\"}]"),new JSONObject(),"INDV",true));
    }
    @Test void FrontendAndBackendUseExactlyTheSameOfficialDictionary()throws Exception {
        JSONObject backend=JSON.parseObject(Files.readString(Path.of("../jeepay-core/src/main/resources/applyment/protocol/huifupay-wechat-fee-rules.json")));
        JSONObject frontend=JSON.parseObject(Files.readString(Path.of("../../jeepay-ui/shared/data/huifupay-wechat-fee-rules.json")));
        assertEquals(backend,frontend);assertEquals(137,backend.getIntValue("sourceRows"));assertEquals(36,backend.getJSONArray("rules").size());
    }
}
