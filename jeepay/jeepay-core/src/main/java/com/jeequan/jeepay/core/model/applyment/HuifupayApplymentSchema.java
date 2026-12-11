package com.jeequan.jeepay.core.model.applyment;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.exception.BizException;
import java.nio.charset.StandardCharsets;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** 斗拱商户（不是分账用户）进件字段契约，服务器和双端共用。 */
public final class HuifupayApplymentSchema {
    public static final String VERSION = "huifupay-form-v1";
    public static final Set<String> OPERATOR_FIELDS = Set.of("settle_config", "cash_config", "elec_acct_config", "activated_products");
    private static final JSONObject SCHEMA;
    static {
        try (var in = HuifupayApplymentSchema.class.getResourceAsStream("/applyment/protocol/huifupay-merchant.json")) {
            SCHEMA = JSON.parseObject(new String(Objects.requireNonNull(in).readAllBytes(), StandardCharsets.UTF_8));
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }
    private HuifupayApplymentSchema() {}
    public static JSONObject schema() { return JSON.parseObject(SCHEMA.toJSONString()); }
    public static JSONObject schema(boolean manager) {
        JSONObject result = schema();
        if (!manager) for (String type : List.of("ENT", "INDV")) result.getJSONArray(type).removeIf(f -> OPERATOR_FIELDS.contains(((JSONObject) f).getString("name")));
        return result;
    }
    public static JSONObject modification(JSONObject data) {
        try (var in = HuifupayApplymentSchema.class.getResourceAsStream("/applyment/protocol/huifupay-modify-fields.json")) {
            JSONArray fields = JSON.parseArray(new String(Objects.requireNonNull(in).readAllBytes(), StandardCharsets.UTF_8));
            JSONObject result = new JSONObject(true);
            for (Object field : fields) if (data.containsKey(field.toString())) result.put(field.toString(), data.get(field.toString()));
            return result;
        } catch (Exception e) { throw new BizException("渠道资料变更字段定义不可用"); }
    }
    public static JSONObject normalize(String type, JSONObject data, boolean submitting) {
        return normalize(type,data,submitting,true);
    }
    /** 平台送审校验资料完整性，渠道费率由运营审核时确认。 */
    public static JSONObject reviewBusiness(JSONObject data) {return normalize("BUSINESS",data,true,false);}
    private static JSONObject normalize(String type, JSONObject data, boolean submitting, boolean requireFees) {
        JSONArray fields = SCHEMA.getJSONArray(type);
        if (fields == null || data == null) throw new BizException("请选择企业/个体工商户或个人商户类型");
        JSONObject result = new JSONObject(true);
        Set<String> allowed = new HashSet<>();
        for (int i = 0; i < fields.size(); i++) {
            JSONObject f = fields.getJSONObject(i); String name = f.getString("name"); allowed.add(name);
            Object value = data.get(name);
            if (value == null || value.toString().isBlank()) {
                if (submitting && f.getBooleanValue("required")) throw new BizException("请填写：" + f.getString("label"));
                continue;
            }
            String text = value instanceof JSONObject || value instanceof JSONArray ? JSON.toJSONString(value) : value.toString().trim();
            if (text.getBytes(StandardCharsets.UTF_8).length > f.getIntValue("maxLength"))
                throw new BizException("字段超长：" + f.getString("label"));
            if ("json".equals(f.getString("kind"))) {
                try {
                    Object parsed = JSON.parse(text);
                    if (!(parsed instanceof JSONObject) && !(parsed instanceof JSONArray)) throw new IllegalArgumentException();
                    if ("array".equals(f.getString("jsonType")) && (!(parsed instanceof JSONArray array) || array.isEmpty())) throw new IllegalArgumentException();
                    if ("object".equals(f.getString("jsonType")) && !(parsed instanceof JSONObject)) throw new IllegalArgumentException();
                } catch (Exception e) { throw new BizException("JSON 格式错误：" + f.getString("label")); }
            }
            result.put(name, text);
        }
        for (String key : data.keySet()) if (!allowed.contains(key)) throw new BizException("不支持的进件字段：" + key);
        if (!submitting) return result;
        if (!"BUSINESS".equals(type)) {
            require(result, "mcc", "district_id", "legal_cert_no", "legal_addr", "card_info");
            if (!Set.of("ONLINE", "OFFLINE", "ALL").contains(result.getString("scene_type"))) throw new BizException("请选择正确的经营场景");
            if (!"ONLINE".equals(result.getString("scene_type"))) require(result, "detail_addr", "store_header_pic", "store_indoor_pic", "store_cashier_desk_pic");
            validateValidity(result, "legal_cert");
            if ("ENT".equals(type)) {
                validateValidity(result, "license");
                if (!Set.of("1", "5", "9").contains(result.getString("ent_type"))) require(result, "reg_capital");
            }
            JSONObject card = JSON.parseObject(result.getString("card_info"));
            require(card, "card_type", "card_name", "card_no");
            if (!Set.of("0", "1", "2").contains(card.getString("card_type"))) throw new BizException("结算账户类型无效");
            if ("INDV".equals(type) && !"1".equals(card.getString("card_type"))) throw new BizException("个人商户只支持本人结算账户");
            if ("ENT".equals(type) && !"5".equals(result.getString("ent_type")) && !"0".equals(card.getString("card_type"))) require(result, "material_card_info");
            if ("0".equals(card.getString("card_type"))) require(result, "reg_acct_pic");
            else {
                require(result, "settle_card_front_pic");
                if ("ENT".equals(type)) require(result, "settle_cert_back_pic", "settle_cert_front_pic");
                if ("2".equals(card.getString("card_type"))) require(result, "auth_entrust_pic");
            }
            if (!result.getString("contact_mobile_no").matches("1\\d{10}") || !result.getString("contact_email").matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))
                throw new BizException("请检查联系人手机号和邮箱");
        } else {
            normalizeChannelConfigs(result, "ali_conf_list", "al_real_name_info", "支付宝",requireFees);
            normalizeChannelConfigs(result, "wx_conf_list", "wx_real_name_info", "微信",requireFees);
            require(result, "agreement_info");
            JSONObject agreement = JSON.parseObject(result.getString("agreement_info"));
            if (!Set.of("0", "1", "3").contains(agreement.getString("agreement_type"))) throw new BizException("请填写协议类型");
            if ("0".equals(agreement.getString("agreement_type"))) require(result, "sign_user_info");
            if (!result.containsKey("wx_conf_list") && !result.containsKey("ali_conf_list")) throw new BizException("至少申请一种微信或支付宝业务");
        }
        return result;
    }
    /** 只清理提交副本，草稿保留原值及暂不使用的实名资料。 */
    private static void normalizeChannelConfigs(JSONObject data, String name, String realNameField, String label, boolean requireFees) {
        if (!data.containsKey(name)) return;
        JSONArray entries = JSON.parseArray(data.getString(name));
        for (int i = 0; i < entries.size(); i++) {
            String location = label + "配置第" + (i + 1) + "项：";
            if (!(entries.get(i) instanceof JSONObject entry)) throw new BizException(location + "必须是 JSON 对象");
            if(requireFees || entry.containsKey("fee_rate")) normalizeFee(entry, "fee_rate", false, location + "手续费");
            normalizeFee(entry, "fee_min_amt", true, location + "最低收取手续费");
            String check = entry.getString("is_check_real_name");
            if (check == null || check.isBlank() || "N".equals(check)) {
                entry.remove(realNameField);
                if (check == null || check.isBlank()) entry.remove("is_check_real_name");
            } else if ("Y".equals(check)) {
                Object value = entry.get(realNameField);
                JSONObject realName;
                try {
                    realName = value instanceof JSONObject object ? object
                            : value instanceof String text ? JSON.parseObject(text) : null;
                } catch (Exception e) { throw new BizException(location + "实名认证信息必须是 JSON 对象"); }
                if (realName == null || realName.isEmpty()) throw new BizException(location + "选择实名认证时请填写实名认证信息");
                entry.put(realNameField, realName.toJSONString());
            } else throw new BizException(location + "是否需要实名认证只能为 Y 或 N");
        }
        data.put(name, entries.toJSONString());
    }
    /** 业务开通的发送副本：外层数组为字符串，微信实名资料为对象。必须在加签前调用。 */
    public static JSONObject businessRequest(JSONObject source) {
        JSONObject result = JSON.parseObject(source.toJSONString());
        // 统一开启汇付托管收银台；由服务端固定注入，并与其他业务参数一同加签。
        result.put("half_pay_host_flag", "Y");
        if (!result.containsKey("wx_conf_list")) return result;
        JSONArray entries = JSON.parseArray(result.getString("wx_conf_list"));
        for (int i = 0; i < entries.size(); i++) {
            JSONObject entry = entries.getJSONObject(i);
            Object value = entry.get("wx_real_name_info");
            if (value == null) continue;
            JSONObject real = value instanceof JSONObject object ? object : JSON.parseObject(value.toString());
            if (real.containsKey("finance_institution_flag")) {
                Object flag = real.get("finance_institution_flag");
                if (flag instanceof Boolean) {
                    // 已经是请求所需的布尔值。
                } else if ("true".equals(flag) || "false".equals(flag)) {
                    real.put("finance_institution_flag", Boolean.valueOf(flag.toString()));
                } else throw new BizException("微信配置第" + (i + 1) + "项：是否金融机构只能为 true 或 false");
            }
            entry.put("wx_real_name_info", real);
        }
        result.put("wx_conf_list", entries.toJSONString());
        return result;
    }
    private static void normalizeFee(JSONObject entry, String field, boolean optional, String label) {
        Object value = entry.get(field);
        String text = value == null ? "" : value.toString().trim();
        if (text.isEmpty()) {
            if (!optional) throw new BizException(label + "不能为空");
            entry.remove(field);
            return;
        }
        if (!text.matches("\\d+(\\.\\d{1,2})?")) throw new BizException(label + "须为非负金额，最多保留两位小数");
        BigDecimal amount = new BigDecimal(text).setScale(2);
        if (optional && amount.signum() <= 0) throw new BizException(label + "须大于 0；不使用时请留空，且需服务商开通此功能");
        String normalized = amount.toPlainString();
        if (normalized.length() > 6) throw new BizException(label + "超出渠道允许的长度（最多 6 位，包含小数点）");
        entry.put(field, normalized);
    }
    private static void validateValidity(JSONObject data, String prefix) {
        require(data, prefix + "_begin_date");
        if (!"1".equals(data.getString(prefix + "_validity_type"))) require(data, prefix + "_end_date");
        for (String key : List.of(prefix + "_begin_date", prefix + "_end_date")) {
            String date = data.getString(key);
            if (date == null || date.isBlank()) continue;
            try { LocalDate.parse(date, DateTimeFormatter.BASIC_ISO_DATE); }
            catch (Exception e) { throw new BizException("证件日期须为有效的 yyyyMMdd 格式"); }
        }
    }
    public static void require(JSONObject data, String... names) {
        for (String name : names) if (data == null || data.getString(name) == null || data.getString(name).isBlank())
            throw new BizException("缺少必填信息：" + fieldLabel(name));
    }
    private static String fieldLabel(String name) {
        for(String type:List.of("ENT","INDV","BUSINESS")) {
            JSONArray fields=SCHEMA.getJSONArray(type);
            for(int i=0;i<fields.size();i++)if(name.equals(fields.getJSONObject(i).getString("name")))return fields.getJSONObject(i).getString("label");
        }
        return name;
    }
}
