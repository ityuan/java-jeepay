package com.jeequan.jeepay.pay.channel.huifupay;

import com.jeequan.jeepay.core.constants.CS;
import com.jeequan.jeepay.core.entity.PayOrder;
import com.jeequan.jeepay.core.exception.ResponseException;
import com.jeequan.jeepay.pay.channel.AbstractChannelNoticeService;
import com.jeequan.jeepay.pay.model.MchAppConfigContext;
import com.jeequan.jeepay.pay.rqrs.msg.ChannelRetMsg;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.tuple.MutablePair;
import org.springframework.stereotype.Service;

@Service
public class HuifupayChannelNoticeService extends AbstractChannelNoticeService {
    @Override public String getIfCode() { return CS.IF_CODE.HUIFUPAY; }
    @Override public MutablePair<String, Object> parseParams(HttpServletRequest request, String urlOrderId, NoticeTypeEnum type) {
        if (type != NoticeTypeEnum.DO_NOTIFY) throw ResponseException.buildText("ERROR");
        HuifupayNotice notice = HuifupayNotice.parse(request, urlOrderId);
        return MutablePair.of(notice.id(), notice);
    }
    @Override public ChannelRetMsg doNotice(HttpServletRequest request, Object params, PayOrder order,
                                           MchAppConfigContext context, NoticeTypeEnum type) {
        try {
            if (type != NoticeTypeEnum.DO_NOTIFY || !getIfCode().equals(order.getIfCode())) throw new SecurityException();
            HuifupayConfig config = HuifupayConfig.from(context);
            HuifupayNotice notice = (HuifupayNotice) params;
            notice.verify(config);
            HuifupayKit.validate(notice.data(), config, order.getPayOrderId(), order.getCreatedAt(), order.getAmount(), false, false);
            ChannelRetMsg result = HuifupayKit.result(notice.data());
            if (result.getChannelState() == ChannelRetMsg.ChannelState.UNKNOWN) throw new SecurityException();
            result.setResponseEntity(textResp(notice.ack()));
            return result;
        } catch (Exception e) {
            throw ResponseException.buildText("ERROR");
        }
    }
}
