package com.jeequan.jeepay.pay.channel.huifupay;

import com.alibaba.fastjson.JSONObject;
import com.jeequan.jeepay.core.constants.CS;
import com.jeequan.jeepay.core.entity.PayOrder;
import com.jeequan.jeepay.pay.channel.IPayOrderQueryService;
import com.jeequan.jeepay.pay.model.MchAppConfigContext;
import com.jeequan.jeepay.pay.rqrs.msg.ChannelRetMsg;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class HuifupayPayOrderQueryService implements IPayOrderQueryService {
    @Autowired private HuifupayClient client;
    @Override public String getIfCode() { return CS.IF_CODE.HUIFUPAY; }
    @Override public ChannelRetMsg query(PayOrder order, MchAppConfigContext context) throws Exception {
        HuifupayConfig config = HuifupayConfig.from(context);
        try {
            boolean hosting = HuifupayHosting.isHosting(order.getWayCode());
            JSONObject data = HuifupayKit.original(config, order.getPayOrderId(), order.getCreatedAt());
            if (hosting) HuifupayHosting.addRequest(data);
            JSONObject response = client.post(config.isv(), hosting ? HuifupayClient.HOSTING_QUERY : HuifupayClient.QUERY, data);
            if (hosting) HuifupayHosting.validateRequest(response, data);
            if (hosting) return HuifupayHosting.queried(response, config, order);
            HuifupayKit.validate(response, config, order.getPayOrderId(), order.getCreatedAt(), order.getAmount(), true, false);
            return HuifupayKit.result(response);
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            return ChannelRetMsg.unknown("斗拱查单未获得可信结果");
        }
    }
}
