package com.jeequan.jeepay.core.model.applyment;

import com.alibaba.fastjson.*;
import com.alibaba.fastjson.parser.Feature;
import com.jeequan.jeepay.core.exception.BizException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.UnaryOperator;

/** 独立实名接口契约，与业务开通中的实名对象分开。 */
public final class HuifupayRealNameSchema {
    private static final JSONObject SCHEMA;
    static {
        try (var in = HuifupayRealNameSchema.class.getResourceAsStream("/applyment/protocol/huifupay-realname.json")) {
            SCHEMA = JSON.parseObject(new String(Objects.requireNonNull(in).readAllBytes(), StandardCharsets.UTF_8));
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }
    private HuifupayRealNameSchema() {}
    public static JSONArray fields(String channel) {
        JSONArray fields = SCHEMA.getJSONArray(channel);
        if (fields == null) throw new BizException("不支持的实名认证渠道");
        return JSON.parseArray(fields.toJSONString());
    }
    /** 仅用于未携带实名展示快照的旧进件，不参与新进件模板发布。 */
    public static JSONArray legacyFields(String channel) {
        try(var in=HuifupayRealNameSchema.class.getResourceAsStream("/applyment/history/huifupay-realname-20261208.json")) {
            return JSON.parseObject(new String(Objects.requireNonNull(in).readAllBytes(),StandardCharsets.UTF_8)).getJSONArray(channel);
        }catch(Exception e){throw new BizException("历史实名表单不可用");}
    }
    public static JSONObject normalize(String channel, JSONObject input, UnaryOperator<String> material) {
        if (input == null || input.toJSONString().length() > 65536) throw new BizException("实名资料为空或过大");
        return object(fields(channel), input, material, "");
    }
    private static JSONObject object(JSONArray fields, JSONObject input, UnaryOperator<String> material, String prefix) {
        JSONObject result = new JSONObject(true); Set<String> allowed = new HashSet<>();
        for (Object item : fields) {
            JSONObject f = (JSONObject) item; String name = f.getString("name"), label = prefix + f.getString("label"); allowed.add(name);
            Object value = input.get(name);
            if (value == null || value.toString().isBlank()) {
                if (f.getBooleanValue("required")) throw new BizException("请填写：" + label);
                continue;
            }
            String text = value instanceof JSON ? JSON.toJSONString(value) : value.toString().trim();
            if ("json".equals(f.getString("kind"))) {
                Object parsed;
                try { parsed = value instanceof JSON ? value : JSON.parse(text, Feature.DisableSpecialKeyDetect); }
                catch (Exception e) { throw new BizException("资料格式错误：" + label); }
                JSONObject definition = f.getJSONObject("definition");
                if ("array".equals(f.getString("jsonType"))) {
                    if (!(parsed instanceof JSONArray array) || array.isEmpty() || array.size() > ("ubo_info_list".equals(name) ? 4 : 20)) throw new BizException("请填写有效列表：" + label);
                    JSONArray clean = new JSONArray();
                    for (Object entry : array) {
                        if (!(entry instanceof JSONObject obj)) throw new BizException("列表项必须为对象：" + label);
                        clean.add(object(definition.getJSONArray("fields"), obj, material, label + " / "));
                    }
                    text = clean.toJSONString();
                } else {
                    if (!(parsed instanceof JSONObject obj)) throw new BizException("请填写有效对象：" + label);
                    text = object(definition.getJSONArray("fields"), obj, material, label + " / ").toJSONString();
                }
            } else {
                if (!(value instanceof String) && !(value instanceof Number)) throw new BizException("字段类型错误：" + label);
                JSONArray options = f.getJSONArray("options");
                if (options != null) {
                    boolean found = false;
                    for (Object option : options) if (text.equals(((JSONObject) option).getString("value"))) found = true;
                    if (!found) throw new BizException("请选择有效编码：" + label);
                }
                if ("material".equals(f.getString("kind"))) text = material.apply(text);
                else if (Set.of("image_list", "finance_license_pics").contains(name)) {
                    List<String> ids = new ArrayList<>();
                    for (String ref : text.split(",")) ids.add(material.apply(ref.trim()));
                    if (ids.size() > ("image_list".equals(name) ? 6 : 5)) throw new BizException("材料数量超限：" + label);
                    text = String.join(",", ids);
                }
                if ("date".equals(f.getString("kind"))) {
                    try { java.time.LocalDate.parse(text, "YYYY-MM-DD".equals(f.getString("valueFormat")) ? java.time.format.DateTimeFormatter.ISO_LOCAL_DATE : java.time.format.DateTimeFormatter.BASIC_ISO_DATE); }
                    catch (Exception e) { throw new BizException("请填写有效日期：" + label); }
                }
                if ("mobile".equals(name) && !text.matches("1\\d{10}")) throw new BizException("请填写有效的联系人手机号");
            }
            if (text.getBytes(StandardCharsets.UTF_8).length > f.getIntValue("maxLength")) throw new BizException("字段超长：" + label);
            result.put(name, text);
        }
        for (String key : input.keySet()) if (!allowed.contains(key)) throw new BizException("不支持的实名字段：" + key);
        return result;
    }
}
