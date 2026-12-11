package com.jeequan.jeepay.pay.applyment;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.exception.BizException;
import com.jeequan.jeepay.core.model.applyment.HuifupayApplymentSchema;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class HuifupayBusinessParamsTest {
    private JSONObject business(String field, JSONObject entry) {
        JSONObject data = new JSONObject();
        data.put("agreement_info", "{\"agreement_type\":\"1\"}");
        JSONArray array = new JSONArray(); array.add(entry); data.put(field, array.toJSONString());
        return data;
    }
    private JSONObject entry() { return JSON.parseObject("{\"pay_scene\":\"2\",\"fee_rate\":\"0.7\",\"mcc\":\"5399\"}"); }

    @Test void businessWireRequestAlwaysEnablesHostingBeforeOptionalWechatFieldsWithoutChangingDraft() {
        for (String originalFlag : List.of("", "N", "Y")) {
            JSONObject source = new JSONObject();
            if (!originalFlag.isEmpty()) source.put("half_pay_host_flag", originalFlag);
            String before = source.toJSONString();
            JSONObject wire = HuifupayApplymentSchema.businessRequest(source);
            assertEquals("Y", wire.getString("half_pay_host_flag"));
            assertEquals(before, source.toJSONString());
            assertEquals(wire, HuifupayApplymentSchema.businessRequest(wire));
        }
        JSONObject aliOnly = business("ali_conf_list", entry());
        assertEquals("Y", HuifupayApplymentSchema.businessRequest(aliOnly).getString("half_pay_host_flag"));
    }

    @Test void businessWireRequestUsesWechatRealNameObjectAndBooleanWithoutChangingSnapshot() {
        for (Object flag : List.of("false", "true", false, true)) {
            JSONObject real = new JSONObject(); real.put("contact_type", "LEGAL");
            real.put("cert_type", "CERTIFICATE_TYPE_2389"); real.put("finance_institution_flag", flag);
            for (Object value : List.of(real, real.toJSONString())) {
                JSONObject wx = entry(); wx.put("is_check_real_name", "Y"); wx.put("wx_real_name_info", value);
                JSONObject source = business("wx_conf_list", wx);
                source.put("ali_conf_list", "[{\"al_real_name_info\":\"{\\\"finance_institution_flag\\\":\\\"false\\\"}\"}]");
                String original = source.toJSONString();
                JSONObject wire = HuifupayApplymentSchema.businessRequest(source);
                // 再次序列化完整请求，检查真正传输后解析得到的类型。
                JSONObject envelope = new JSONObject(); envelope.put("data", wire);
                JSONObject data = JSON.parseObject(envelope.toJSONString()).getJSONObject("data");
                assertEquals("Y", data.getString("half_pay_host_flag"));
                assertInstanceOf(String.class, data.get("wx_conf_list"));
                JSONObject sent = JSON.parseArray(data.getString("wx_conf_list")).getJSONObject(0);
                assertInstanceOf(JSONObject.class, sent.get("wx_real_name_info"));
                JSONObject sentReal = sent.getJSONObject("wx_real_name_info");
                assertInstanceOf(Boolean.class, sentReal.get("finance_institution_flag"));
                assertEquals(Boolean.valueOf(flag.toString()), sentReal.get("finance_institution_flag"));
                assertEquals("LEGAL", sentReal.getString("contact_type"));
                assertEquals(source.getString("ali_conf_list"), data.getString("ali_conf_list"));
                assertEquals(original, source.toJSONString());
                assertEquals(wire, HuifupayApplymentSchema.businessRequest(wire));
            }
        }
    }

    @Test void businessWireRequestRejectsInvalidFinanceFlagRatherThanSilentlyUsingFalse() {
        JSONObject wx = entry(); wx.put("wx_real_name_info", "{\"finance_institution_flag\":\"N\"}");
        assertThrows(BizException.class, () -> HuifupayApplymentSchema.businessRequest(business("wx_conf_list", wx)));
    }

    @Test void emptyMinimumFeeAndDisabledRealNameAreOmittedWithoutChangingDraft() {
        for (String channel : List.of("ali_conf_list", "wx_conf_list")) {
            String real = channel.startsWith("ali") ? "al_real_name_info" : "wx_real_name_info";
            JSONObject entry = entry(); entry.put("fee_min_amt", " "); entry.put("is_check_real_name", "N");
            entry.put(real, "{\"contact_person_info\":\"{\\\"name\\\":\\\"saved contact\\\"}\"}");
            entry.put("future_option", "preserved");
            JSONObject draft = business(channel, entry); String original = draft.toJSONString();
            JSONObject saved = HuifupayApplymentSchema.normalize("BUSINESS", draft, false);
            assertEquals(draft.getString(channel), saved.getString(channel));
            JSONObject outgoing = JSON.parseArray(HuifupayApplymentSchema.normalize("BUSINESS", draft, true).getString(channel)).getJSONObject(0);
            assertFalse(outgoing.containsKey("fee_min_amt")); assertFalse(outgoing.containsKey(real));
            assertEquals("N", outgoing.getString("is_check_real_name"));
            assertEquals("0.70", outgoing.getString("fee_rate"));
            assertEquals("preserved", outgoing.getString("future_option"));
            assertEquals(original, draft.toJSONString());
        }
    }

    @Test void validMinimumFeeAndEnabledRealNameRemainJsonStrings() {
        for (String channel : List.of("ali_conf_list", "wx_conf_list")) {
            String real = channel.startsWith("ali") ? "al_real_name_info" : "wx_real_name_info";
            JSONObject entry = entry(); entry.put("fee_rate", "0"); entry.put("fee_min_amt", "0.1");
            entry.put("is_check_real_name", "Y"); entry.put(real, "{\"micro_biz_type\":\"MICRO_TYPE_ONLINE\"}");
            JSONObject outgoing = JSON.parseArray(HuifupayApplymentSchema.normalize("BUSINESS", business(channel, entry), true).getString(channel)).getJSONObject(0);
            assertEquals("0.00", outgoing.getString("fee_rate")); assertEquals("0.10", outgoing.getString("fee_min_amt"));
            assertInstanceOf(String.class, outgoing.get(real));
            assertEquals("MICRO_TYPE_ONLINE", JSON.parseObject(outgoing.getString(real)).getString("micro_biz_type"));
        }
    }

    @Test void invalidFeesAreRejectedLocallyWithFieldAndRow() {
        for (String field : List.of("fee_rate", "fee_min_amt")) {
            for (String invalid : List.of("-1", "0.001", "1e-2", "abc", "1000.00")) {
                JSONObject entry = entry(); entry.put(field, invalid);
                BizException error = assertThrows(BizException.class, () -> HuifupayApplymentSchema.normalize("BUSINESS", business("ali_conf_list", entry), true));
                assertTrue(error.getMessage().contains("支付宝配置第1项"));
            }
        }
        for (String zero : List.of("0", "0.00")) {
            JSONObject entry = entry(); entry.put("fee_min_amt", zero);
            assertThrows(BizException.class, () -> HuifupayApplymentSchema.normalize("BUSINESS", business("ali_conf_list", entry), true));
        }
        JSONObject entry = entry(); entry.remove("fee_rate");
        assertThrows(BizException.class, () -> HuifupayApplymentSchema.normalize("BUSINESS", business("ali_conf_list", entry), true));
    }

    @Test void realNameFlagAndObjectShapeAreValidatedOnlyWhenSubmitted() {
        for (Object value : List.of("", "[]", "{}", "broken")) {
            JSONObject entry = entry(); entry.put("is_check_real_name", "Y"); entry.put("al_real_name_info", value);
            JSONObject draft = business("ali_conf_list", entry);
            assertDoesNotThrow(() -> HuifupayApplymentSchema.normalize("BUSINESS", draft, false));
            assertThrows(BizException.class, () -> HuifupayApplymentSchema.normalize("BUSINESS", draft, true));
        }
        JSONObject entry = entry(); entry.put("is_check_real_name", "yes");
        assertThrows(BizException.class, () -> HuifupayApplymentSchema.normalize("BUSINESS", business("ali_conf_list", entry), true));
        var invalid = new JSONObject(); invalid.put("agreement_info", "{\"agreement_type\":\"1\"}"); invalid.put("ali_conf_list", "[\"not an object\"]");
        assertThrows(BizException.class, () -> HuifupayApplymentSchema.normalize("BUSINESS", invalid, true));
    }
    @Test void unionConfigurationHasOnlyThreeServiceProviderRatesAsJsonArrayString() {
        JSONObject config=JSON.parseObject("{\"applymentUnionDebitFeeRate\":\"0.38\",\"applymentUnionCreditFeeRateUp\":\"0.6\",\"applymentUnionCreditFeeRateDown\":\"0\"}");
        String before=config.toJSONString();
        JSONArray list=JSON.parseArray(com.jeequan.jeepay.core.model.applyment.HuifupayMerchantBusiness.unionConfiguration(config));
        assertEquals(1,list.size());JSONObject row=list.getJSONObject(0);
        assertEquals(java.util.Set.of("debit_fee_rate","credit_fee_rate_up","credit_fee_rate_down"),row.keySet());
        assertEquals("0.38",row.getString("debit_fee_rate"));assertEquals("0.60",row.getString("credit_fee_rate_up"));
        assertEquals("0.00",row.getString("credit_fee_rate_down"));assertEquals(before,config.toJSONString());
        assertEquals("0.38",JSON.parseObject("{\"union_conf_list\":"+JSON.toJSONString(list.toJSONString())+"}")
                .getJSONArray("union_conf_list").getJSONObject(0).getString("debit_fee_rate"));
    }
    @Test void unionRatesRequireAllThreeAndRejectInvalidPercentages() {
        var keys=List.of("applymentUnionDebitFeeRate","applymentUnionCreditFeeRateUp","applymentUnionCreditFeeRateDown");
        JSONObject valid=new JSONObject();for(String key:keys)valid.put(key,"0.60");
        for(String key:keys) {
            for(String invalid:List.of("-0.01","100.01","0.601","NaN")) {
                JSONObject bad=new JSONObject(valid);bad.put(key,invalid);
                assertThrows(BizException.class,()->com.jeequan.jeepay.core.model.applyment.HuifupayMerchantBusiness.validateConfiguredRates(bad));
                assertThrows(BizException.class,()->com.jeequan.jeepay.core.model.applyment.HuifupayMerchantBusiness.unionConfiguration(bad));
            }
            JSONObject missing=new JSONObject(valid);missing.remove(key);
            assertThrows(BizException.class,()->com.jeequan.jeepay.core.model.applyment.HuifupayMerchantBusiness.unionConfiguration(missing));
        }
    }

}
