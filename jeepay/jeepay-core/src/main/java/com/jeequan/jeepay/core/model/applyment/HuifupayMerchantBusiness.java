package com.jeequan.jeepay.core.model.applyment;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.exception.BizException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** 商户可填产品和协议资料；渠道费率只取运营维护的服务商参数。 */
public final class HuifupayMerchantBusiness {
    private HuifupayMerchantBusiness() {}
    public static final Set<String> CONTROLLED = Set.of("fee_rate", "fee_min_amt", "fee_rule_id", "pay_channel_id");
    public static final Set<String> FIELDS = Set.of("short_name", "sign_user_info", "agreement_info", "ali_conf_list", "wx_conf_list");
    public static JSONObject editable(JSONObject business) {
        JSONObject result=business==null?new JSONObject():JSON.parseObject(business.toJSONString());
        for(String name:List.of("ali_conf_list","wx_conf_list")) if(result.containsKey(name)) {
            JSONArray entries=JSON.parseArray(result.getString(name));
            for(Object item:entries) for(String field:CONTROLLED)((JSONObject)item).remove(field);
            result.put(name,entries.toJSONString());
        }
        result.keySet().retainAll(FIELDS);
        return result;
    }
    public static JSONObject prepare(JSONObject business, JSONObject config, boolean submitting) {
        JSONObject result=business==null?new JSONObject():JSON.parseObject(business.toJSONString());
        if(!FIELDS.containsAll(result.keySet()))throw new BizException("不支持的商户业务配置字段");
        if(result.containsKey("agreement_info")) {
            JSONObject agreement=JSON.parseObject(result.getString("agreement_info"));
            if(agreement==null||!Set.of("agreement_type").containsAll(agreement.keySet())||!"0".equals(agreement.getString("agreement_type")))throw new BizException("商户进件仅支持电子协议");
        }
        for(String name:List.of("ali_conf_list","wx_conf_list")) if(result.containsKey(name)) {
            JSONArray entries=JSON.parseArray(result.getString(name));
            String label=name.equals("ali_conf_list")?"支付宝":"微信";
            String rate=configuredRate(config,name.equals("ali_conf_list")?"applymentAliFeeRate":"applymentWxFeeRate",label);
            if(submitting&&rate==null)throw new BizException("请联系运营在服务商汇付斗拱参数中配置"+label+"进件默认费率后重新保存资料");
            for(Object item:entries) {
                if(!(item instanceof JSONObject entry))throw new BizException("业务场景配置须为 JSON 对象");
                if(entry.keySet().stream().anyMatch(CONTROLLED::contains))throw new BizException("渠道费率、费率规则及子渠道号由运营维护，商户不能提交");
                if(rate!=null)entry.put("fee_rate",rate);
            }
            result.put(name,entries.toJSONString());
        }
        return result;
    }
    /** 业务开通/修改仅发送这三个受控费率，不能使用商户提交的银联参数。 */
    public static String unionConfiguration(JSONObject config) {
        JSONObject entry = new JSONObject(true);
        String[][] fields = {
                {"debit_fee_rate", "applymentUnionDebitFeeRate", "银联二维码借记卡"},
                {"credit_fee_rate_up", "applymentUnionCreditFeeRateUp", "银联二维码贷记卡1000元以上"},
                {"credit_fee_rate_down", "applymentUnionCreditFeeRateDown", "银联二维码贷记卡1000元及以下"}};
        for (String[] field : fields) {
            String rate = configuredRate(config, field[1], field[2]);
            if (rate == null) throw new BizException("请在所属服务商汇付斗拱参数中配置" + field[2] + "进件默认费率");
            entry.put(field[0], rate);
        }
        JSONArray list = new JSONArray(); list.add(entry);
        return list.toJSONString();
    }
    public static void validateConfiguredRates(JSONObject config) {
        configuredRate(config,"applymentAliFeeRate","支付宝");
        configuredRate(config,"applymentWxFeeRate","微信");
        configuredRate(config,"applymentUnionDebitFeeRate","银联二维码借记卡");
        configuredRate(config,"applymentUnionCreditFeeRateUp","银联二维码贷记卡1000元以上");
        configuredRate(config,"applymentUnionCreditFeeRateDown","银联二维码贷记卡1000元及以下");
    }
    private static String configuredRate(JSONObject config,String key,String label) {
        String configured=config==null?null:config.getString(key);
        if(configured==null||configured.isBlank())return null;
        try {
            BigDecimal amount=new BigDecimal(configured).setScale(2,RoundingMode.UNNECESSARY);
            if(amount.signum()<0||amount.compareTo(new BigDecimal("100"))>0)throw new ArithmeticException();
            return amount.toPlainString();
        }catch(Exception e){throw new BizException("请运营核对服务商"+label+"进件默认费率，单位为百分比，范围 0～100，最多两位小数");}
    }

}
