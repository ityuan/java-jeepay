package com.jeequan.jeepay.pay.channel.huifupay;

import com.alibaba.fastjson.JSONObject;
import java.util.*;

/** 仅持有白名单诊断字段，不保留原始响应、签名、证件、图片或密钥。 */
public final class HuifupayResponseException extends SecurityException {
    public enum Reason { INVALID_JSON, MISSING_DATA, MISSING_SIGNATURE, BAD_SIGNATURE, INVALID_CODE, CHANNEL_REJECTED, MISSING_FILE_ID, CONTEXT_MISMATCH }
    private final Reason reason;
    private final String providerCode;
    private final String summary;
    public HuifupayResponseException(Reason reason, JSONObject envelope) {
        this(reason, diagnostics(reason, envelope), true);
    }
    private HuifupayResponseException(Reason reason, JSONObject safe, boolean sanitized) {
        super("汇付响应校验未通过：" + safe.toJSONString());
        this.reason = reason;
        this.providerCode = safe.getString("providerCode");
        this.summary = safe.toJSONString();
    }
    public String taskErrorCode() { return "HF_" + reason.name() + (providerCode == null ? "" : "_" + providerCode); }
    public String safeSummary() { return summary; }
    private static JSONObject diagnostics(Reason reason, JSONObject envelope) {
        JSONObject result = new JSONObject(true);
        result.put("reason", reason.name());
        result.put("hasData", envelope != null && envelope.get("data") != null);
        result.put("hasSign", envelope != null && envelope.get("sign") instanceof String s && !s.isBlank());
        JSONObject body = null;
        try { if (envelope != null) body = envelope.getJSONObject("data"); } catch (Exception ignored) { }
        for (JSONObject source : Arrays.asList(body, envelope)) {
            if (source == null) continue;
            String code = source.getString("resp_code");
            if (code != null && code.matches("[0-9]{8}")) result.putIfAbsent("providerCode", code);
            // 不输出自由文本，避免渠道在错误描述中回显姓名、证件号或请求内容。
            String description = source.getString("resp_desc");
            if (description != null && !result.containsKey("providerHint")) {
                if (description.contains("签名") || description.contains("验签")) result.put("providerHint", "SIGNATURE");
                else if (description.contains("产品") || description.contains("product_id")) result.put("providerHint", "PRODUCT");
                else if (description.contains("系统号") || description.contains("sys_id")) result.put("providerHint", "SYSTEM_ID");
                else if (description.contains("权限") || description.contains("未开通")) result.put("providerHint", "PERMISSION");
                else if (description.contains("参数")) result.put("providerHint", "PARAMETER");
            }
        }
        return result;
    }
}
