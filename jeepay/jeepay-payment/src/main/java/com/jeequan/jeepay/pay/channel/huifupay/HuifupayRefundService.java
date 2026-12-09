package com.jeequan.jeepay.pay.channel.huifupay;

import com.alibaba.fastjson.JSONObject;
import com.jeequan.jeepay.core.constants.CS;
import com.jeequan.jeepay.core.entity.*;
import com.jeequan.jeepay.pay.channel.AbstractRefundService;
import com.jeequan.jeepay.pay.model.MchAppConfigContext;
import com.jeequan.jeepay.pay.rqrs.msg.ChannelRetMsg;
import com.jeequan.jeepay.pay.rqrs.refund.RefundOrderRQ;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class HuifupayRefundService extends AbstractRefundService {
    @Autowired private HuifupayClient client;
    @Override public String getIfCode() { return CS.IF_CODE.HUIFUPAY; }
    @Override public String preCheck(RefundOrderRQ rq, RefundOrder refund, PayOrder order) {
        if (refund.getRefundAmount() == null || refund.getRefundAmount() <= 0 || refund.getRefundAmount() > order.getAmount()) {
            return "退款金额不合法";
        }
        return null;
    }
    @Override public ChannelRetMsg refund(RefundOrderRQ rq, RefundOrder refund, PayOrder order,
                                          MchAppConfigContext context) throws Exception {
        HuifupayConfig config = HuifupayConfig.from(context);
        JSONObject data = HuifupayKit.original(config, order.getPayOrderId(), order.getCreatedAt());
        data.put("req_date", HuifupayKit.date(refund.getCreatedAt()));
        data.put("req_seq_id", refund.getRefundOrderId());
        data.put("ord_amt", HuifupayKit.amount(refund.getRefundAmount()));
        data.put("notify_url", getNotifyUrl(refund.getRefundOrderId()));
        return execute(config, data, refund, false);
    }
    @Override public ChannelRetMsg query(RefundOrder refund, MchAppConfigContext context) throws Exception {
        HuifupayConfig config = HuifupayConfig.from(context);
        return execute(config, HuifupayKit.original(config, refund.getRefundOrderId(), refund.getCreatedAt()), refund, true);
    }
    private ChannelRetMsg execute(HuifupayConfig config, JSONObject data, RefundOrder refund, boolean query) {
        try {
            JSONObject result = client.post(config.isv(), query ? HuifupayClient.REFUND_QUERY : HuifupayClient.REFUND, data);
            HuifupayKit.validate(result, config, refund.getRefundOrderId(), refund.getCreatedAt(), refund.getRefundAmount(), query, true);
            return HuifupayKit.result(result);
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            return ChannelRetMsg.unknown("斗拱退款结果待确认，请查询退款订单");
        }
    }
}
