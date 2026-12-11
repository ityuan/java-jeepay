package com.jeequan.jeepay.pay.applyment;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.model.params.huifupay.HuifupayIsvParams;
import com.jeequan.jeepay.pay.channel.huifupay.*;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.util.*;

/** 斗拱商户进件：开户、业务开通、申请状态；不混用 /v2/user 用户开户接口。 */
@Component
public class HuifupayApplymentAdapter {
    public static final String ENT = "/v2/merchant/basicdata/ent";
    public static final String INDV = "/v2/merchant/basicdata/indv";
    public static final String OPEN = "/v2/merchant/busi/open";
    public static final String STATUS = "/v2/merchant/basicdata/status/query";
    public static final String DETAIL = "/v2/merchant/basicdata/query";
    private final HuifupayClient client;
    public HuifupayApplymentAdapter(HuifupayClient client) { this.client = client; }
    public JSONObject post(HuifupayIsvParams config, String path, JSONObject data) throws Exception {
        JSONObject result = client.post(config, path, data);
        String req = result.getString("req_seq_id");
        String date = result.getString("req_date");
        if ((req != null && !Objects.equals(req, data.getString("req_seq_id"))) || (date != null && !Objects.equals(date, data.getString("req_date"))))
            throw new SecurityException("进件响应流水不匹配");
        return result;
    }
    public JSONObject picture(HuifupayIsvParams config, JSONObject data, byte[] bytes, String type) throws Exception {
        return client.picture(config, data, bytes, type);
    }
    public static boolean success(JSONObject response) { return "00000000".equals(response.getString("resp_code")); }
    public static String auditState(String state) {
        return switch (state == null ? "" : state) {
            case "Y" -> "APPROVED";
            case "N", "F" -> "REJECTED";
            case "P" -> "REVIEWING";
            default -> "UNKNOWN";
        };
    }
    public static JSONArray array(JSONObject data, String key) {
        Object value = data.get(key);
        if (value instanceof JSONArray a) return a;
        if (value instanceof String s && !s.isBlank()) return JSON.parseArray(s);
        return new JSONArray();
    }
    /** 只有当前查询返回的真实状态用于就绪判断；不将本地申请的产品当成已开通。 */
    public static JSONObject status(JSONObject data) {
        JSONObject result = new JSONObject(); result.put("auditState", auditState(data.getString("apply_status")));
        JSONObject products = new JSONObject();
        products.put("WX", product(array(data, "wx_conf_result_list"), "wx_conf_status"));
        products.put("ALI", product(array(data, "ali_conf_result_list"), "ali_conf_status"));
        result.put("products", products);
        JSONObject realNames = new JSONObject(), realNameReasons = new JSONObject(); JSONArray confirmLinks = new JSONArray();
        for (String channel : List.of("WX", "ALI")) {
            JSONArray entries = array(data, "WX".equals(channel) ? "wx_conf_result_list" : "ali_conf_result_list");
            JSONArray states = new JSONArray(), reasons = new JSONArray();
            for (int i = 0; i < entries.size(); i++) {
                JSONObject entry = entries.getJSONObject(i); String state = entry.getString("real_name_applyment_stat");
                if (state != null && !states.contains(state)) states.add(state);
                String reason = entry.getString("real_name_applyment_desc");
                if (reason != null && !reason.isBlank() && !reasons.contains(reason)) reasons.add(reason);
                String link = confirmationLink(entry.getString("qrcode_data"));
                if (link != null && !confirmLinks.contains(link)) confirmLinks.add(link);
            }
            realNames.put(channel, states);
            realNameReasons.put(channel, reasons);
        }
        result.put("realNameStates", realNames); result.put("realNameReasons", realNameReasons); result.put("confirmLinks", confirmLinks);
        JSONArray links = new JSONArray(); String sign = "UNKNOWN";
        JSONArray agreements = array(data, "agreement_info_list");
        JSONArray agreementDetails = new JSONArray();
        if (!agreements.isEmpty()) {
            sign = "SIGNED";
            for (int i = 0; i < agreements.size(); i++) {
                JSONObject a = agreements.getJSONObject(i);
                String type = a.getString("agreement_type"), con = a.getString("con_stat");
                String state = "0".equals(type) ? switch (con == null ? "" : con) {
                    case "5" -> "SIGNED";
                    case "3" -> "PENDING";
                    case "4" -> "PROCESSING";
                    case "2", "6", "7", "8" -> "FAILED";
                    default -> "UNKNOWN";
                } : Set.of("1", "3").contains(type == null ? "" : type) ? "NOT_REQUIRED" : "UNKNOWN";
                if ("FAILED".equals(state)) sign = "FAILED";
                else if (!"FAILED".equals(sign) && "UNKNOWN".equals(state)) sign = "UNKNOWN";
                else if (!Set.of("FAILED", "UNKNOWN").contains(sign) && Set.of("PENDING", "PROCESSING").contains(state)) sign = "PROCESSING";
                String link = safeLink(a.getString("agreement_link"));
                if (link != null) links.add(link);
                JSONObject item = new JSONObject();
                item.put("name", a.getString("agreement_name")); item.put("type", type);
                item.put("state", state); item.put("channelState", con); item.put("link", link);
                agreementDetails.add(item);
            }
        }
        result.put("signState", sign); result.put("signLinks", links); result.put("agreements", agreementDetails); return result;
    }
    private static String product(JSONArray list, String status) {
        if (list.isEmpty()) return "NOT_CONFIRMED";
        boolean failed = false, pending = false;
        for (int i = 0; i < list.size(); i++) {
            String value = list.getJSONObject(i).getString(status);
            failed |= "F".equals(value); pending |= !"S".equals(value);
        }
        return failed ? "FAILED" : pending ? "PENDING" : "OPENED";
    }
    public static String safeLink(String link) {
        if (link == null) return null;
        try {
            URI uri = URI.create(link); String host = uri.getHost();
            if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getUserInfo() == null && host != null &&
                    (host.equals("huifu.com") || host.endsWith(".huifu.com") || host.equals("fdd.com") || host.endsWith(".fdd.com"))) return link;
        } catch (Exception ignored) { }
        return null;
    }
    private static String confirmationLink(String link) {
        if (safeLink(link) != null) return link;
        if (link == null) return null;
        try {
            URI uri = URI.create(link); String host = uri.getHost();
            if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getUserInfo() == null && host != null &&
                    (host.endsWith(".alipay.com") || host.endsWith(".weixin.qq.com") || host.equals("pay.weixin.qq.com"))) return link;
        } catch (Exception ignored) { }
        return null;
    }
}
