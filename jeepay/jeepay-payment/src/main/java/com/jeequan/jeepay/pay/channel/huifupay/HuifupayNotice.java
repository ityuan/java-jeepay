package com.jeequan.jeepay.pay.channel.huifupay;

import com.alibaba.fastjson.JSONObject;
import com.jeequan.jeepay.core.exception.ResponseException;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;

record HuifupayNotice(String rawData, String sign, JSONObject data) {
    static HuifupayNotice parse(HttpServletRequest request, String urlOrderId) {
        try {
            String raw = request.getParameter("resp_data");
            String sign = request.getParameter("sign");
            if (StringUtils.isAnyBlank(raw, sign)) throw new IllegalArgumentException();
            JSONObject data = JSONObject.parseObject(raw);
            String id = data.getString("req_seq_id");
            if (StringUtils.isBlank(id) || (StringUtils.isNotBlank(urlOrderId) && !urlOrderId.equals(id))) {
                throw new IllegalArgumentException();
            }
            return new HuifupayNotice(raw, sign, data);
        } catch (Exception e) {
            throw ResponseException.buildText("ERROR");
        }
    }
    void verify(HuifupayConfig config) {
        if (!HuifupaySignUtils.verifyNotification(rawData, sign, config.isv().getHuifuPublicKey())) {
            throw new SecurityException("斗拱通知验签失败");
        }
    }
    String id() { return data.getString("req_seq_id"); }
    String ack() { return "RECV_ORD_ID_" + id(); }
}
