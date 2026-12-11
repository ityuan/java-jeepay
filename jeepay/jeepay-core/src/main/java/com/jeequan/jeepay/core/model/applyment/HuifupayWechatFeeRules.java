package com.jeequan.jeepay.core.model.applyment;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.exception.BizException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** 官方微信费率规则表；CID 按主体和场景选择，不能由 MCC 或费率数值推算。 */
public final class HuifupayWechatFeeRules {
    private HuifupayWechatFeeRules() {}
    private static final JSONArray RULES;
    static {
        try(var stream=HuifupayWechatFeeRules.class.getResourceAsStream("/applyment/protocol/huifupay-wechat-fee-rules.json")) {
            RULES=JSON.parseObject(new String(Objects.requireNonNull(stream).readAllBytes(),StandardCharsets.UTF_8)).getJSONArray("rules");
        }catch(Exception e){throw new ExceptionInInitializerError(e);}
    }
    public static JSONObject normalize(JSONObject business,JSONObject basic,String merchantType,boolean confirmed) {
        JSONObject result=business==null?new JSONObject():JSON.parseObject(business.toJSONString());
        if(result.getString("wx_conf_list")==null)return result;
        boolean individual="INDV".equals(merchantType),micro=individual||"5".equals(basic.getString("ent_type"));
        String subject=individual?"小微":Map.of("1","政府机关","2","企业","3","企业","4","企业","5","个体户","6","社会组织","7","事业单位","9","社会组织").get(Objects.toString(basic.getString("ent_type"),""));
        JSONArray entries=JSON.parseArray(result.getString("wx_conf_list"));
        for(int i=0;i<entries.size();i++) {
            JSONObject entry=entries.getJSONObject(i);String prefix="微信配置对象第"+(i+1)+"项：",code=entry.getString("fee_rule_id");
            if(micro&&(entry.getString("mcc")==null||entry.getString("mcc").isBlank()))throw new BizException(prefix+"请填写经营类目（MCC）");
            if(code==null||code.isBlank()) {
                if(confirmed&&!micro)throw new BizException(prefix+"请选择适用于当前主体和场景的微信费率规则号");
            } else {
                String scene=entry.getString("pay_scene");
                boolean valid=RULES.stream().map(value->(JSONObject)value).anyMatch(rule->code.equals(rule.getString("value"))&&Objects.equals(subject,rule.getString("subject"))&&rule.getJSONArray("scenes").contains(scene));
                if(!valid)throw new BizException(prefix+"微信费率规则号不适用于当前主体或支付场景，请重新选择");
                if(!micro)entry.remove("mcc");
            }
        }
        result.put("wx_conf_list",entries.toJSONString());return result;
    }
}
