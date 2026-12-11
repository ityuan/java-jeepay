package com.jeequan.jeepay.pay.channel.huifupay;

import com.jeequan.jeepay.core.constants.CS;
import com.jeequan.jeepay.core.entity.RefundOrder;
import com.jeequan.jeepay.core.exception.ResponseException;
import com.jeequan.jeepay.pay.channel.AbstractChannelRefundNoticeService;
import com.jeequan.jeepay.pay.model.MchAppConfigContext;
import com.jeequan.jeepay.pay.rqrs.msg.ChannelRetMsg;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.tuple.MutablePair;
import org.springframework.stereotype.Service;

@Service
public class HuifupayChannelRefundNoticeService extends AbstractChannelRefundNoticeService {
    @Override public String getIfCode() { return CS.IF_CODE.HUIFUPAY; }
    @Override public MutablePair<String, Object> parseParams(HttpServletRequest request, String urlOrderId, NoticeTypeEnum type) {
        HuifupayNotice notice = HuifupayNotice.parse(request, urlOrderId);
        return MutablePair.of(notice.id(), notice);
    }
    @Override public ChannelRetMsg doNotice(HttpServletRequest request, Object params, RefundOrder refund,
                                           MchAppConfigContext context, NoticeTypeEnum type) {
        try {
            if (!getIfCode().equals(refund.getIfCode())) throw new SecurityException();
            HuifupayConfig config = HuifupayConfig.from(context);
            HuifupayNotice notice = (HuifupayNotice) params;
            notice.verify(config);
            // 必须先对收到的原文验签，再转换托管退款通知中的业务码字段。
            var data = HuifupayHosting.isHosting(refund.getWayCode()) ? HuifupayHosting.refundNotice(notice.data()) : notice.data();
            HuifupayKit.validate(data, config, refund.getRefundOrderId(), refund.getCreatedAt(), refund.getRefundAmount(), false, true);
            ChannelRetMsg result = HuifupayKit.result(data);
            result.setChannelOriginResponse(notice.rawData());
            if (result.getChannelState() == ChannelRetMsg.ChannelState.UNKNOWN) throw new SecurityException();
            result.setResponseEntity(textResp(notice.ack()));
            return result;
        } catch (Exception e) {
            throw ResponseException.buildText("ERROR");
        }
    }
}
