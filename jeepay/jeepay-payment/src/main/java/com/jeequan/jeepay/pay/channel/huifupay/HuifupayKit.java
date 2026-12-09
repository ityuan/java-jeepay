package com.jeequan.jeepay.pay.channel.huifupay;

import com.alibaba.fastjson.JSONObject;
import com.jeequan.jeepay.pay.rqrs.msg.ChannelRetMsg;
import org.apache.commons.lang3.StringUtils;
import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;

final class HuifupayKit {
    private HuifupayKit() {}
    static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    static String date(Date date) {
        if (date == null) throw new IllegalArgumentException("缺少原交易创建时间");
        return DateTimeFormatter.BASIC_ISO_DATE.format(date.toInstant().atZone(ZONE).toLocalDate());
    }
    static String amount(Long cents) {
        if (cents == null || cents <= 0) throw new IllegalArgumentException("金额必须为正整数分");
        return BigDecimal.valueOf(cents, 2).toPlainString();
    }
    static JSONObject base(HuifupayConfig config) {
        JSONObject data = new JSONObject();
        data.put("huifu_id", config.mch().getHuifuId());
        return data;
    }
    static JSONObject original(HuifupayConfig config, String id, Date createdAt) {
        JSONObject data = base(config);
        data.put("org_req_seq_id", id);
        data.put("org_req_date", date(createdAt));
        return data;
    }
    static boolean accepted(JSONObject data) {
        return "00000000".equals(data.getString("resp_code")) || "00000100".equals(data.getString("resp_code"));
    }
    static ChannelRetMsg result(JSONObject data) {
        String state = data.getString("trans_stat");
        ChannelRetMsg result;
        if ("S".equals(state) && accepted(data)) {
            result = ChannelRetMsg.confirmSuccess(channelId(data));
        } else if ("F".equals(state)) {
            result = ChannelRetMsg.confirmFail(channelId(data), data.getString("resp_code"), data.getString("resp_desc"));
        } else if ("P".equals(state) || "I".equals(state)) {
            result = ChannelRetMsg.waiting();
        } else {
            result = ChannelRetMsg.unknown("斗拱交易状态待确认");
        }
        result.setChannelOrderId(channelId(data));
        result.setChannelErrCode(data.getString("resp_code"));
        result.setChannelErrMsg(data.getString("resp_desc"));
        result.setChannelOriginResponse(data.toJSONString());
        result.setNeedQuery(result.getChannelState() == ChannelRetMsg.ChannelState.WAITING
                || result.getChannelState() == ChannelRetMsg.ChannelState.UNKNOWN);
        return result;
    }
    static String channelId(JSONObject data) {
        return StringUtils.firstNonBlank(data.getString("hf_seq_id"), data.getString("org_hf_seq_id"));
    }
    static void validate(JSONObject data, HuifupayConfig config, String id, Date createdAt,
                         Long cents, boolean query, boolean refund) {
        String idField = query ? "org_req_seq_id" : "req_seq_id";
        String dateField = query ? "org_req_date" : "req_date";
        String amountField = refund ? "ord_amt" : "trans_amt";
        // 有值时始终核对；终态必须具备商户、订单、请求日期及金额。
        boolean terminal = accepted(data) || "S".equals(data.getString("trans_stat")) || "F".equals(data.getString("trans_stat"));
        equal(data, "huifu_id", config.mch().getHuifuId(), terminal);
        equal(data, idField, id, terminal);
        equal(data, dateField, date(createdAt), terminal);
        String value = data.getString(amountField);
        if (StringUtils.isNotBlank(value)) {
            if (new BigDecimal(value).movePointRight(2).longValueExact() != cents) {
                throw new SecurityException("汇付斗拱金额不匹配");
            }
        } else if (terminal) {
            throw new SecurityException("汇付斗拱响应缺少金额");
        }
    }
    private static void equal(JSONObject data, String field, String expected, boolean required) {
        String actual = data.getString(field);
        if ((required || StringUtils.isNotBlank(actual)) && !StringUtils.equals(actual, expected)) {
            throw new SecurityException("汇付斗拱响应字段不匹配: " + field);
        }
    }
}
