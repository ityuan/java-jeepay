package com.jeequan.jeepay.pay.channel.huifupay;

import com.alibaba.fastjson.JSONObject;
import com.jeequan.jeepay.core.constants.CS;
import com.jeequan.jeepay.core.entity.PayOrder;
import com.jeequan.jeepay.pay.channel.IPayOrderCloseService;
import com.jeequan.jeepay.pay.model.MchAppConfigContext;
import com.jeequan.jeepay.pay.rqrs.msg.ChannelRetMsg;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import java.util.Date;
import java.util.UUID;

@Service
public class HuifupayPayOrderCloseService implements IPayOrderCloseService {
    @Autowired private HuifupayClient client;
    @Override public String getIfCode() { return CS.IF_CODE.HUIFUPAY; }
    @Override public ChannelRetMsg close(PayOrder order, MchAppConfigContext context) throws Exception {
        HuifupayConfig config = HuifupayConfig.from(context);
        JSONObject data = HuifupayKit.original(config, order.getPayOrderId(), order.getCreatedAt());
        data.put("req_seq_id", "C" + UUID.randomUUID().toString().replace("-", ""));
        data.put("req_date", HuifupayKit.date(new Date()));
        try {
            JSONObject result = client.post(config.isv(), HuifupayHosting.isHosting(order.getWayCode()) ? HuifupayClient.HOSTING_CLOSE : HuifupayClient.CLOSE, data);
            if (!config.mch().getHuifuId().equals(result.getString("huifu_id"))
                    || !order.getPayOrderId().equals(result.getString("org_req_seq_id"))
                    || !data.getString("req_seq_id").equals(result.getString("req_seq_id"))
                    || !data.getString("req_date").equals(result.getString("req_date"))) {
                return ChannelRetMsg.unknown("斗拱关单响应不匹配");
            }
            if (HuifupayHosting.isHosting(order.getWayCode())) return HuifupayHosting.closed(result, data);
            return HuifupayKit.result(result); // S 仅表示关单操作成功，不表示原支付成功。
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            return ChannelRetMsg.unknown("斗拱关单结果待确认");
        }
    }
}
