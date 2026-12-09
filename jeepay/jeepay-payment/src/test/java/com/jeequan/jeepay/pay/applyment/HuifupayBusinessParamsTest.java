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
}
