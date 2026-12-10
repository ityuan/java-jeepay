package com.jeequan.jeepay.core.model.applyment;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.exception.BizException;
import java.util.*;

/** Published presentation schema; channel protocol constraints remain owned by the adapter. */
public final class ApplymentDefinition {
    private ApplymentDefinition() {}
    public static boolean installed(String code) { return "huifupay".equals(code); }
    public static JSONObject builtin(String code) {
        if (!installed(code)) throw new BizException("该渠道尚未安装进件适配器");
        JSONObject result=HuifupayApplymentSchema.schema();
        for(String type:List.of("ENT","INDV","BUSINESS")) for(Object item:result.getJSONArray(type)) {
            JSONObject f=(JSONObject)item;String name=f.getString("name");
            String group="主体资料";
            if ("BUSINESS".equals(type)) group="支付业务及协议配置";
            else if(name.contains("card")||name.contains("settle")||name.contains("acct")) group="结算资料";
            else if(name.startsWith("legal")||name.startsWith("contact")) group="法人及联系人";
            else if(name.contains("store")||name.contains("addr")||name.contains("mcc")||name.contains("area")||name.contains("district")||name.contains("prov")||name.contains("scene")||name.contains("busi")) group="经营资料";
            f.put("group",group);
        }
        protocolOptionLabels(result);
        result.put("version",HuifupayApplymentSchema.VERSION);return result;
    }
    private static void protocolOptionLabels(Object value) {
        if(value instanceof JSONObject object) {
            JSONArray options=object.getJSONArray("options");
            if(options!=null)for(int i=0;i<options.size();i++){JSONObject option=options.getJSONObject(i);if(!option.containsKey("label"))option.put("label",option.getString("value"));}
            for(Object child:object.values())protocolOptionLabels(child);
        } else if(value instanceof JSONArray array)for(Object child:array)protocolOptionLabels(child);
    }
    public static JSONObject validate(String code,String json,String version) {
        if(version==null||!version.matches("[A-Za-z0-9._-]{1,64}"))throw new BizException("请填写有效的进件表单版本");
        if(json==null||json.isBlank())throw new BizException("请先在支付接口中配置进件表单 JSON，不能使用静态模板回退");
        if(json.length()>524288)throw new BizException("进件表单定义过长");
        JSONObject input;
        try{input=JSON.parseObject(json);}catch(Exception e){throw new BizException("进件表单须为 JSON 对象");}
        if(input==null||!Set.of("ENT","INDV","BUSINESS","REALNAME","WX_MERCHANT","version").containsAll(input.keySet()))throw new BizException("不支持的表单定义属性");
        if(!input.keySet().containsAll(Set.of("ENT","INDV","BUSINESS","REALNAME","WX_MERCHANT")))throw new BizException("进件配置须完整包含 ENT、INDV、BUSINESS、REALNAME 和 WX_MERCHANT");
        JSONObject base=builtin(code),result=new JSONObject(true);
        for(String type:List.of("ENT","INDV","BUSINESS"))result.put(type,validateFields(input.getJSONArray(type),base.getJSONArray(type)));
        if(input.containsKey("REALNAME")) {
            JSONObject names=input.getJSONObject("REALNAME"),clean=new JSONObject();
            if(names==null||!Set.of("WX","ALI").equals(names.keySet()))throw new BizException("实名表单需完整包含 WX 和 ALI");
            for(String channel:List.of("WX","ALI"))clean.put(channel,validateFields(names.getJSONArray(channel),HuifupayRealNameSchema.fields(channel)));
            result.put("REALNAME",clean);
        }
        if(input.containsKey("WX_MERCHANT")) {
            JSONArray fields=input.getJSONArray("WX_MERCHANT");
            Set<String> allowed=Set.of("wx_woa_app_id","wx_woa_path","wx_woa_secret","wx_applet_app_id","wx_applet_secret","bank_channel_no");
            if(fields==null||fields.size()!=allowed.size())throw new BizException("请完整配置微信商户字段");
            Set<String> seen=new HashSet<>();
            for(int i=0;i<fields.size();i++) {
                JSONObject field=fields.getJSONObject(i);String name=field.getString("name");
                if(!allowed.contains(name)||!seen.add(name)||!Set.of("text","password").contains(field.getString("kind")))throw new BizException("微信商户表单字段无效");
                if(!Set.of("name","label","required","maxLength","kind","scenes","description").containsAll(field.keySet()))throw new BizException("不支持的微信商户字段属性");
                int max=field.getIntValue("maxLength"),limit=name.equals("wx_woa_path")?512:name.endsWith("secret")?64:name.equals("bank_channel_no")?32:20;
                if(max<1||max>limit)throw new BizException("微信商户字段长度不可超出接口限制");
                if(name.endsWith("secret")&&!"password".equals(field.getString("kind")))throw new BizException("密钥控件必须使用 password");
                validateText(field);
                JSONArray scenes=field.getJSONArray("scenes");if(scenes==null||scenes.isEmpty())throw new BizException("请配置微信字段适用场景");
                for(Object scene:scenes)if(!Set.of("2","3","4","5").contains(scene.toString()))throw new BizException("微信字段场景无效");
            }
            result.put("WX_MERCHANT",JSON.parseArray(fields.toJSONString()));
        }
        result.put("version",version);return result;
    }
    /** Compare normalized content: formatting and JSON object key order are not form changes. */
    public static JSONObject validateUpdate(String code, String json, String version, String oldJson, String oldVersion) {
        JSONObject schema = validate(code, json, version);
        if (oldJson != null && Objects.equals(oldVersion, version)
                && !validate(code, oldJson, oldVersion).equals(schema)) {
            throw new BizException("表单定义已变更，请递增表单版本");
        }
        return schema;
    }

    private static JSONArray validateFields(JSONArray input,JSONArray canonical) {
        if(input==null||input.size()!=canonical.size())throw new BizException("请完整保留渠道字段；字段协议与必填校验由服务端维护");
        Map<String,JSONObject> base=new HashMap<>();for(int i=0;i<canonical.size();i++)base.put(canonical.getJSONObject(i).getString("name"),canonical.getJSONObject(i));
        JSONArray clean=new JSONArray();
        for(int i=0;i<input.size();i++) {
            JSONObject field=input.getJSONObject(i),contract=base.remove(field.getString("name"));
            if(contract==null)throw new BizException("字段重复或未被渠道适配器支持");
            if(!Set.of("name","label","description","group","required","condition","maxLength","kind","jsonType","valueFormat","definition","options","fileType","fileTypeByField").containsAll(field.keySet()))throw new BizException("不支持的表单字段属性");
            JSONObject result=JSON.parseObject(contract.toJSONString());
            for(String key:List.of("name","required","condition","maxLength","kind","jsonType","valueFormat","fileType","fileTypeByField"))
                if(field.containsKey(key)&&!Objects.equals(field.get(key),contract.get(key)))throw new BizException("渠道字段协议不可通过页面修改："+field.getString("name")+"."+key);
            if(contract.containsKey("definition")&&!field.containsKey("definition"))throw new BizException("请在 JSON 中完整配置嵌套字段："+field.getString("name"));
            if(contract.containsKey("options")&&!field.containsKey("options"))throw new BizException("请在 JSON 中完整配置字段选项："+field.getString("name"));
            validateText(field);
            for(String key:List.of("label","description","group"))if(field.containsKey(key))result.put(key,field.get(key));
            if(field.containsKey("options")) {
                JSONArray options=field.getJSONArray("options"),codes=contract.getJSONArray("options");
                if(options==null||options.size()>1000)throw new BizException("字段选项无效");
                Set<String> seen=new HashSet<>();
                for(int j=0;j<options.size();j++) {
                    JSONObject option=options.getJSONObject(j);String value=option.getString("value");
                    if(value==null||!seen.add(value)||!Set.of("value","label").containsAll(option.keySet())||option.getString("label")==null)throw new BizException("字段选项无效");
                    if(codes!=null&&!codes.stream().anyMatch(item->value.equals(JSON.parseObject(JSON.toJSONString(item)).getString("value"))))throw new BizException("选项编码未被渠道适配器支持");
                }
                result.put("options",JSON.parseArray(options.toJSONString()));
            }
            if(field.containsKey("definition")) {
                JSONObject definition=field.getJSONObject("definition"),expected=contract.getJSONObject("definition");
                if(expected==null||definition==null||!Objects.equals(expected.getString("type"),definition.getString("type"))||!Set.of("label","type","fields").containsAll(definition.keySet()))throw new BizException("嵌套表单定义无效");
                JSONObject nested=new JSONObject();nested.put("type",expected.getString("type"));nested.put("label",definition.getString("label"));nested.put("fields",validateFields(definition.getJSONArray("fields"),expected.getJSONArray("fields")));result.put("definition",nested);
            }
            clean.add(result);
        }
        return clean;
    }
    private static void validateText(JSONObject field) {
        for(String key:List.of("label","description","group"))if(field.containsKey(key)) {
            Object value=field.get(key);int limit=key.equals("description")?4000:1000;
            if(!(value instanceof String text)||text.length()>limit||(!key.equals("description")&&text.isBlank()))throw new BizException("字段标签、分组或说明无效");
        }
    }
    public static JSONObject forActor(JSONObject schema,boolean manager) {
        JSONObject result=JSON.parseObject(schema.toJSONString());
        if(!manager) {
            for(String type:List.of("ENT","INDV"))result.getJSONArray(type).removeIf(f->HuifupayApplymentSchema.OPERATOR_FIELDS.contains(((JSONObject)f).getString("name")));
            result.getJSONArray("BUSINESS").removeIf(f -> !HuifupayMerchantBusiness.FIELDS.contains(((JSONObject)f).getString("name")));
            for(Object item:result.getJSONArray("BUSINESS")) {
                JSONObject field=(JSONObject)item;
                if(Set.of("ali_conf_list","wx_conf_list").contains(field.getString("name")))
                    field.getJSONObject("definition").getJSONArray("fields").removeIf(f -> HuifupayMerchantBusiness.CONTROLLED.contains(((JSONObject)f).getString("name")));
            }
        }
        return result;
    }
}
