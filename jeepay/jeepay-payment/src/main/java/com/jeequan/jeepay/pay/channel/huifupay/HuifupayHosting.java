package com.jeequan.jeepay.pay.channel.huifupay;

import com.alibaba.fastjson.JSONObject;
import com.jeequan.jeepay.core.constants.CS;
import com.jeequan.jeepay.core.entity.PayOrder;
import com.jeequan.jeepay.core.exception.BizException;
import com.jeequan.jeepay.pay.rqrs.msg.ChannelRetMsg;
import com.jeequan.jeepay.pay.rqrs.payorder.payway.HuifuCashierOrderRQ;
import org.apache.commons.lang3.StringUtils;
import java.net.URI;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.Set;
import java.util.UUID;

/** 托管预下单与聚合正扫使用不同端点；链接和跳转均不代表付款成功。 */
final class HuifupayHosting {
    private HuifupayHosting() { }
    private static final Set<String> TYPES = Set.of("T_JSAPI", "A_JSAPI", "A_NATIVE", "U_NATIVE", "U_JSAPI",
            "ONLINE_PAY_B2B", "ONLINE_PAY_B2C", "QUICK_PAY", "LARGE_PAY", "Y_H5");
    static boolean isHosting(String way) { return CS.PAY_WAY_CODE.HUIFU_CASHIER.equals(way); }

    static JSONObject preorder(HuifuCashierOrderRQ rq, PayOrder order, HuifupayConfig config, String notifyUrl) {
        if (StringUtils.isBlank(config.isv().getHostingProjectId())) throw new BizException("请在汇付斗拱服务商参数中配置统一收银台项目号");
        if (config.isv().getHostingProjectId().length() > 32) throw new BizException("统一收银台项目号长度不能超过32位");
        JSONObject extra = JSONObject.parseObject(StringUtils.defaultIfBlank(rq.getChannelExtra(), "{}"));
        String requestType = StringUtils.defaultIfBlank(extra.getString("requestType"), "M");
        if (!Set.of("M", "P").contains(requestType)) throw new BizException("统一收银台 requestType 仅支持 M/H5、P/PC");
        if (StringUtils.isNotBlank(rq.getPayDataType()) && !Set.of(CS.PAY_DATA_TYPE.PAY_URL,
                CS.PAY_DATA_TYPE.CODE_URL, CS.PAY_DATA_TYPE.CODE_IMG_URL).contains(rq.getPayDataType()))
            throw new BizException("统一收银台仅支持 payUrl、codeUrl、codeImgUrl");
        JSONObject data = HuifupayKit.base(config);
        data.put("req_date", HuifupayKit.date(order.getCreatedAt())); data.put("req_seq_id", order.getPayOrderId());
        data.put("trans_amt", HuifupayKit.amount(order.getAmount())); data.put("goods_desc", order.getSubject());
        data.put("pre_order_type", "1"); data.put("notify_url", notifyUrl);
        // 固定不合单、不切换，避免一个本地订单对应多个支付尝试/金额分摊。
        data.put("multi_pay_way_flag", "N"); data.put("merge_pay_flag", "N");
        if (order.getExpiredTime() != null) data.put("time_expire", DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
                .format(order.getExpiredTime().toInstant().atZone(HuifupayKit.ZONE)));
        JSONObject hosting = new JSONObject(); hosting.put("project_id", config.isv().getHostingProjectId());
        String title = StringUtils.defaultIfBlank(config.isv().getHostingProjectTitle(), "汇付统一收银台");
        if (title.length() > 64) throw new BizException("统一收银台项目标题长度不能超过64位");
        hosting.put("project_title", title); hosting.put("request_type", requestType);
        if (StringUtils.isNotBlank(order.getReturnUrl())) {
            webUrl(order.getReturnUrl(), false); hosting.put("callback_url", order.getReturnUrl());
        }
        data.put("hosting_data", hosting.toJSONString());
        String types = extra.getString("transType");
        if (StringUtils.isNotBlank(types)) {
            for (String type : types.split(",", -1)) if (!TYPES.contains(type)) throw new BizException("统一收银台 transType 存在不支持的支付类型");
            data.put("trans_type", types);
        }
        // 不上送自有公众号 AppID/OpenID，授权及支付页面由托管项目负责。
        if (StringUtils.isNotBlank(config.mch().getTerminalDeviceData()))
            data.put("terminal_device_data", JSONObject.parseObject(config.mch().getTerminalDeviceData()).toJSONString());
        return data;
    }
    static JSONObject refundNotice(JSONObject original) {
        JSONObject data = new JSONObject(original);
        if (StringUtils.isNotBlank(data.getString("sub_resp_code"))) {
            if (!"TRANS_REFUND".equals(data.getString("trans_type"))) throw new SecurityException("不是退款通知");
            if (StringUtils.isNotBlank(data.getString("resp_code")) && !data.getString("resp_code").equals(data.getString("sub_resp_code")))
                throw new SecurityException("退款通知业务码冲突");
            data.put("resp_code", data.getString("sub_resp_code"));
            if (StringUtils.isBlank(data.getString("resp_desc"))) data.put("resp_desc", data.getString("sub_resp_desc"));
        }
        return data;
    }
    static void addRequest(JSONObject data) {
        data.put("req_date", HuifupayKit.date(new Date()));
        data.put("req_seq_id", "HQ" + UUID.randomUUID().toString().replace("-", ""));
    }
    static void validateRequest(JSONObject response, JSONObject request) {
        for (String key : Set.of("req_seq_id", "req_date")) equal(response, key, request.getString(key), HuifupayKit.accepted(response));
    }
    static void validatePreorder(JSONObject data, HuifupayConfig config, PayOrder order) {
        boolean accepted = HuifupayKit.accepted(data);
        equal(data, "huifu_id", config.mch().getHuifuId(), accepted);
        equal(data, "req_seq_id", order.getPayOrderId(), accepted);
        equal(data, "req_date", HuifupayKit.date(order.getCreatedAt()), accepted);
        if (data.containsKey("trans_amt")) HuifupayKit.validate(data, config, order.getPayOrderId(), order.getCreatedAt(), order.getAmount(), false, false);
        if (accepted && StringUtils.isBlank(data.getString("pre_order_id"))) throw new SecurityException("统一收银台缺少预下单号");
    }
    static String jumpUrl(JSONObject data) { String url = data.getString("jump_url"); webUrl(url, true); return url; }
    private static void webUrl(String value, boolean https) {
        try {
            URI uri = URI.create(value);
            if (uri.getHost() == null || uri.getUserInfo() != null || !("https".equalsIgnoreCase(uri.getScheme())
                    || (!https && "http".equalsIgnoreCase(uri.getScheme())))) throw new IllegalArgumentException();
        } catch (Exception e) { throw new IllegalArgumentException("统一收银台链接必须为有效的" + (https ? "HTTPS" : "HTTP(S)") + "地址"); }
    }
    static ChannelRetMsg queried(JSONObject data, HuifupayConfig config, PayOrder order) {
        HuifupayKit.validate(data, config, order.getPayOrderId(), order.getCreatedAt(), order.getAmount(), true, false);
        JSONObject normalized = new JSONObject(data);
        String state = data.getString("order_stat");
        if (HuifupayKit.accepted(data) && StringUtils.isNotBlank(state)) {
            String trans = switch (state) { case "1", "3", "6" -> "S"; case "5" -> "F"; case "2", "4" -> "P"; default -> null; };
            // 只有明确的预下单结果能落终态；相互矛盾的交易状态留待核验。
            if (trans == null || ("S".equals(trans) && "F".equals(data.getString("trans_stat")))
                    || ("F".equals(trans) && "S".equals(data.getString("trans_stat")))) {
                ChannelRetMsg ret = ChannelRetMsg.unknown("汇付统一收银台交易状态待核验"); ret.setNeedQuery(true); return ret;
            }
            normalized.put("trans_stat", trans);
        }
        ChannelRetMsg result = HuifupayKit.result(normalized);
        result.setChannelOriginResponse(data.toJSONString()); return result;
    }
    static ChannelRetMsg closed(JSONObject result, JSONObject request) {
        equal(result, "huifu_id", request.getString("huifu_id"), true);
        equal(result, "org_req_seq_id", request.getString("org_req_seq_id"), true);
        equal(result, "org_req_date", request.getString("org_req_date"), true);
        validateRequest(result, request);
        ChannelRetMsg ret = HuifupayKit.accepted(result) && "S".equals(result.getString("close_stat"))
                && !"S".equals(result.getString("org_trans_stat")) ? ChannelRetMsg.confirmSuccess(null)
                : ChannelRetMsg.unknown("汇付统一收银台关单结果待确认，请查询订单");
        ret.setChannelOriginResponse(result.toJSONString()); return ret;
    }
    private static void equal(JSONObject data, String key, String expected, boolean required) {
        if ((required || data.containsKey(key)) && !StringUtils.equals(data.getString(key), expected))
            throw new SecurityException("统一收银台响应字段不匹配: " + key);
    }
}
