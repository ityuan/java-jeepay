package com.jeequan.jeepay.core.model.applyment;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.exception.BizException;
import java.net.URI;
import java.util.*;

/** 微信商户配置独立于业务开通报文，按线上/线下与子渠道分组。 */
public final class HuifupayWechatConfig {
    private HuifupayWechatConfig() {}
    private static final Map<String,Integer> FIELDS=Map.of("wx_woa_app_id",20,"wx_woa_path",512,"wx_woa_secret",64,"wx_applet_app_id",20,"wx_applet_secret",64,"bank_channel_no",32);
    public static JSONObject normalize(JSONObject input) {
        JSONObject result=new JSONObject(true);
        if(input==null)return result;
        for(String key:input.keySet()) {
            if(!FIELDS.containsKey(key))throw new BizException("不支持的微信商户配置字段："+key);
            String value=input.getString(key);if(value==null||value.isBlank())continue;
            value=value.trim();if(value.length()>FIELDS.get(key))throw new BizException("微信商户配置字段超长："+key);
            if(key.endsWith("app_id")&&!value.matches("wx[a-zA-Z0-9]{16}"))throw new BizException("请填写有效的微信 AppID："+key);
            if(key.equals("wx_woa_path")) {
                try{URI uri=URI.create(value);if(!Set.of("http","https").contains(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null||uri.getQuery()!=null||uri.getFragment()!=null||!value.endsWith("/"))throw new IllegalArgumentException();}
                catch(Exception e){throw new BizException("微信公众号授权目录须为以 / 结尾的 HTTP(S) 地址，不含查询参数");}
            }
            result.put(key,value);
        }
        return result;
    }
    public static void validateScenes(JSONObject business) {
        for(String name:List.of("ali_conf_list","wx_conf_list"))if(business.getString(name)!=null) {
            JSONArray entries=JSON.parseArray(business.getString(name));
            for(Object item:entries){String scene=((JSONObject)item).getString("pay_scene");if(!(name.startsWith("ali")?Set.of("1","2"):Set.of("2","3","4","5")).contains(scene==null?"":scene))throw new BizException(name.startsWith("ali")?"支付宝仅支持线上/线下扫码场景":"微信仅支持线上/线下公众号、小程序场景");}
        }
    }
    public static List<JSONObject> plan(JSONObject payload,boolean required) {
        JSONObject business=payload.getJSONObject("business"), config=payload.getJSONObject("wxMerchantConfig");
        if(business==null||business.getString("wx_conf_list")==null||config==null)return List.of(); // 未申请微信场景或未填写微信配置时不生成计划
        config=normalize(config);
        Map<String,JSONObject> groups=new LinkedHashMap<>();
        for(Object item:JSON.parseArray(business.getString("wx_conf_list"))) {
            JSONObject entry=(JSONObject)item;String scene=entry.getString("pay_scene");
            if(!Set.of("2","3","4","5").contains(scene==null?"":scene)){if(required)throw new BizException("微信仅支持线上/线下公众号、小程序场景");else continue;}
            String type=Set.of("4","5").contains(scene)?"01":"02";
            String bank=entry.getString("pay_channel_id");
            if(required&&bank!=null&&!bank.isBlank()&&config.containsKey("bank_channel_no")&&!bank.equals(config.getString("bank_channel_no")))throw new BizException("微信渠道号与场景子渠道不一致，多子渠道场景请留空公共微信渠道号");
            if(bank==null||bank.isBlank())bank=config.getString("bank_channel_no");
            if(bank==null)bank="";
            JSONObject target=groups.computeIfAbsent(type+":"+bank,k->{JSONObject data=new JSONObject(true);data.put("fee_type",type);return data;});
            if(!bank.isBlank())target.put("bank_channel_no",bank);
            boolean woa=Set.of("2","4").contains(scene);
            for(String key:woa?List.of("wx_woa_app_id","wx_woa_path","wx_woa_secret"):List.of("wx_applet_app_id","wx_applet_secret"))if(config.containsKey(key))target.put(key,config.get(key));
            if(required && (!target.containsKey(woa?"wx_woa_app_id":"wx_applet_app_id") || (woa&&!target.containsKey("wx_woa_path"))))throw new BizException(woa?"请填写微信公众号 AppID 和授权目录":"请填写微信小程序 AppID");
        }
        return new ArrayList<>(groups.values());
    }
    public static JSONObject failure(JSONObject expected,JSONObject response) {
        JSONArray records=response.getJSONArray("atu_config_bo_fail_list");if(records==null)return null;
        for(int index=0;index<records.size();index++) {
            JSONObject record=records.getJSONObject(index);
            if(!Objects.equals(expected.getString("fee_type"),record.getString("fee_type")))continue;
            if(expected.containsKey("bank_channel_no")&&!Objects.equals(expected.getString("bank_channel_no"),record.getString("bank_channel_no")))continue;
            boolean match=true;
            for(String key:List.of("wx_woa_app_id","wx_woa_path","wx_applet_app_id"))if(expected.containsKey(key)&&!Objects.equals(expected.getString(key),record.getString(key)))match=false;
            if(match)return record;
        }
        return null;
    }
    public static boolean verified(JSONObject expected,JSONObject response) {
        if(!"00000000".equals(response.getString("resp_code")))return false;
        JSONArray records=response.getJSONArray("atu_config_bo_list");if(records==null)return false;
        List<JSONObject> matches=new ArrayList<>();
        for(int index=0;index<records.size();index++) {
            JSONObject record=records.getJSONObject(index);
            if(!Objects.equals(expected.getString("fee_type"),record.getString("fee_type")))continue;
            String bank=expected.getString("bank_channel_no");if(bank!=null&&!bank.equals(record.getString("bank_channel_no")))continue;
            matches.add(record);
        }
        // 未指定子渠道时不能把其他子渠道的记录视作默认渠道。
        if(expected.getString("bank_channel_no")==null&&matches.size()!=1)return false;
        for(JSONObject record:matches) {
            JSONArray values=record.getJSONArray("wx_config_list");
            if(values==null)continue; // 不能只信受理字段，必须匹配微信配置结果且未受管控
            boolean all=true;
            for(String key:List.of("wx_woa_app_id","wx_woa_path","wx_applet_app_id"))if(expected.containsKey(key)) {
                String type=key.equals("wx_applet_app_id")?"1":key.equals("wx_woa_app_id")?"2":"3";boolean found=false;
                for(int index=0;index<values.size();index++){JSONObject config=values.getJSONObject(index);if(type.equals(config.getString("config_type"))&&expected.getString(key).equals(config.getString("config_value"))&&!"Y".equals(config.getString("control_flag")))found=true;}
                all&=found;
            }
            if(all)return true;
        }
        return false;
    }
}
