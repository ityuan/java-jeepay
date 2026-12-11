package com.jeequan.jeepay.pay.channel.huifupay;

import com.alibaba.fastjson.JSONObject;
import com.jeequan.jeepay.core.constants.CS;
import com.jeequan.jeepay.core.entity.PayOrder;
import com.jeequan.jeepay.core.exception.BizException;
import com.jeequan.jeepay.pay.channel.AbstractPaymentService;
import com.jeequan.jeepay.pay.model.MchAppConfigContext;
import com.jeequan.jeepay.pay.rqrs.AbstractRS;
import com.jeequan.jeepay.pay.rqrs.msg.ChannelRetMsg;
import com.jeequan.jeepay.pay.rqrs.payorder.UnifiedOrderRQ;
import com.jeequan.jeepay.pay.rqrs.payorder.UnifiedOrderRS;
import com.jeequan.jeepay.pay.rqrs.payorder.payway.*;
import com.jeequan.jeepay.pay.util.ApiResBuilder;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import java.time.format.DateTimeFormatter;
import java.util.Set;

@Service
public class HuifupayPaymentService extends AbstractPaymentService {
    private static final Set<String> WAYS = Set.of(CS.PAY_WAY_CODE.HUIFU_CASHIER, CS.PAY_WAY_CODE.WX_JSAPI, CS.PAY_WAY_CODE.WX_LITE,
            CS.PAY_WAY_CODE.WX_BAR, CS.PAY_WAY_CODE.ALI_JSAPI, CS.PAY_WAY_CODE.ALI_QR, CS.PAY_WAY_CODE.ALI_BAR);
    @Autowired private HuifupayClient client;
    @Override public String getIfCode() { return CS.IF_CODE.HUIFUPAY; }
    @Override public boolean isSupport(String wayCode) { return wayCode != null && WAYS.contains(wayCode); }
    @Override public String preCheck(UnifiedOrderRQ rq, PayOrder order) {
        if (!isSupport(order.getWayCode())) return "汇付斗拱不支持该支付方式";
        if (!"cny".equalsIgnoreCase(order.getCurrency())) return "汇付斗拱仅支持人民币";
        if (order.getAmount() == null || order.getAmount() <= 0) return "支付金额必须大于零";
        if (isDivisionOrder(order)) return "汇付斗拱当前通道未开通分账能力";
        if (CS.PAY_WAY_CODE.WX_BAR.equals(order.getWayCode()) && StringUtils.isBlank(((WxBarOrderRQ) rq).getAuthCode())) return "付款码不能为空";
        if (CS.PAY_WAY_CODE.ALI_BAR.equals(order.getWayCode()) && StringUtils.isBlank(((AliBarOrderRQ) rq).getAuthCode())) return "付款码不能为空";
        if ((CS.PAY_WAY_CODE.WX_JSAPI.equals(order.getWayCode()) || CS.PAY_WAY_CODE.WX_LITE.equals(order.getWayCode())
                || CS.PAY_WAY_CODE.ALI_JSAPI.equals(order.getWayCode())) && StringUtils.isBlank(rq.getChannelUserId())) return "渠道用户标识不能为空";
        return null;
    }

    @Override public AbstractRS pay(UnifiedOrderRQ rq, PayOrder order, MchAppConfigContext context) throws Exception {
        HuifupayConfig config = HuifupayConfig.from(context);
        if (HuifupayHosting.isHosting(order.getWayCode())) return hostingPay((HuifuCashierOrderRQ) rq, order, config);
        JSONObject data = buildRequest(rq, order, config, getNotifyUrl(order.getPayOrderId()));
        UnifiedOrderRS response = newResponse(order.getWayCode());
        try {
            JSONObject result = client.post(config.isv(), isBar(order.getWayCode()) ? HuifupayClient.MICROPAY : HuifupayClient.JSPAY, data);
            HuifupayKit.validate(result, config, order.getPayOrderId(), order.getCreatedAt(), order.getAmount(), false, false);
            ChannelRetMsg ret = HuifupayKit.result(result);
            if (!isBar(order.getWayCode()) && HuifupayKit.accepted(result)
                    && ret.getChannelState() == ChannelRetMsg.ChannelState.WAITING) {
                populatePayData(response, result);
                ret.setChannelAttach(response.buildPayData());
            }
            response.setChannelRetMsg(ret);
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            ChannelRetMsg ret = ChannelRetMsg.unknown("斗拱下单结果待确认，请查询订单");
            ret.setNeedQuery(true);
            response.setChannelRetMsg(ret);
        }
        return response;
    }

    private AbstractRS hostingPay(HuifuCashierOrderRQ rq, PayOrder order, HuifupayConfig config) throws Exception {
        JSONObject data = HuifupayHosting.preorder(rq, order, config, getNotifyUrl(order.getPayOrderId()));
        HuifuCashierOrderRS rs = new HuifuCashierOrderRS();
        try {
            JSONObject result = client.post(config.isv(), HuifupayClient.HOSTING_PREORDER, data);
            HuifupayHosting.validatePreorder(result, config, order);
            if (HuifupayKit.accepted(result)) {
                String url = HuifupayHosting.jumpUrl(result);
                switch (org.apache.commons.lang3.StringUtils.defaultIfBlank(rq.getPayDataType(), CS.PAY_DATA_TYPE.PAY_URL)) {
                    case CS.PAY_DATA_TYPE.CODE_URL -> rs.setCodeUrl(url);
                    case CS.PAY_DATA_TYPE.CODE_IMG_URL -> rs.setCodeImgUrl(sysConfigService.getDBApplicationConfig().genScanImgUrl(url));
                    default -> rs.setPayUrl(url);
                }
                ChannelRetMsg ret = ChannelRetMsg.waiting();
                ret.setChannelOrderId(result.getString("pre_order_id"));
                ret.setChannelOriginResponse(result.toJSONString());
                ret.setChannelAttach(rs.buildPayData());
                ret.setNeedQuery(true);
                rs.setChannelRetMsg(ret);
            } else {
                // 官方明确的参数错误/业务执行失败允许重建订单；重复流水或系统异常仍须查单。
                ChannelRetMsg ret = java.util.Set.of("10000000", "90000000").contains(StringUtils.defaultString(result.getString("resp_code")))
                        ? ChannelRetMsg.confirmFail(null, result.getString("resp_code"), result.getString("resp_desc"))
                        : HuifupayKit.result(result);
                ret.setChannelOriginResponse(result.toJSONString());
                rs.setChannelRetMsg(ret);
            }
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            ChannelRetMsg ret = ChannelRetMsg.unknown("汇付统一收银台下单结果待确认，请查询订单");
            ret.setNeedQuery(true); rs.setChannelRetMsg(ret);
        }
        return rs;
    }

    static JSONObject buildRequest(UnifiedOrderRQ rq, PayOrder order, HuifupayConfig config, String notifyUrl) {
        JSONObject data = HuifupayKit.base(config);
        data.put("req_date", HuifupayKit.date(order.getCreatedAt()));
        data.put("req_seq_id", order.getPayOrderId());
        data.put("trans_amt", HuifupayKit.amount(order.getAmount()));
        data.put("goods_desc", order.getSubject());
        data.put("notify_url", notifyUrl);
        if (order.getExpiredTime() != null) data.put("time_expire", DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
                .format(order.getExpiredTime().toInstant().atZone(HuifupayKit.ZONE)));
        String way = order.getWayCode();
        if (isBar(way)) {
            data.put("auth_code", CS.PAY_WAY_CODE.WX_BAR.equals(way) ? ((WxBarOrderRQ) rq).getAuthCode() : ((AliBarOrderRQ) rq).getAuthCode());
        } else if (CS.PAY_WAY_CODE.ALI_QR.equals(way)) {
            data.put("trade_type", "A_NATIVE");
        } else if (CS.PAY_WAY_CODE.ALI_JSAPI.equals(way)) {
            data.put("trade_type", "A_JSAPI");
            JSONObject ali = new JSONObject(); ali.put("buyer_id", rq.getChannelUserId());
            data.put("alipay_data", ali.toJSONString());
        } else {
            boolean mini = CS.PAY_WAY_CODE.WX_LITE.equals(way);
            String appId = mini ? config.mch().getWxLiteAppId() : config.mch().getWxAppId();
            if (StringUtils.isBlank(appId)) throw new BizException("请配置斗拱对应的微信公众号/小程序 AppID");
            data.put("trade_type", mini ? "T_MINIAPP" : "T_JSAPI");
            JSONObject wx = new JSONObject(); wx.put("sub_appid", appId); wx.put("sub_openid", rq.getChannelUserId());
            data.put("wx_data", wx.toJSONString());
        }
        if (StringUtils.isNotBlank(config.mch().getTerminalDeviceData())) {
            data.put("terminal_device_data", JSONObject.parseObject(config.mch().getTerminalDeviceData()).toJSONString());
        }
        JSONObject risk = new JSONObject();
        String clientIp = StringUtils.firstNonBlank(order.getClientIp(), rq.getClientIp());
        if (StringUtils.isNotBlank(clientIp)) risk.put("ip_addr", clientIp);
        // 仅接受文档中的设备及风控扩展，不允许调用方覆盖金额、商户号、通知地址或交易标识。
        if (StringUtils.isNotBlank(rq.getChannelExtra())) {
            JSONObject extra = JSONObject.parseObject(rq.getChannelExtra());
            for (String key : Set.of("terminal_device_data", "risk_check_data")) {
                if (extra.containsKey(key)) data.put(key, extra.getJSONObject(key).toJSONString());
            }
        }
        if (!data.containsKey("risk_check_data") && !risk.isEmpty()) data.put("risk_check_data", risk.toJSONString());
        return data;
    }

    private static boolean isBar(String way) { return CS.PAY_WAY_CODE.WX_BAR.equals(way) || CS.PAY_WAY_CODE.ALI_BAR.equals(way); }
    private static UnifiedOrderRS newResponse(String way) {
        return switch (way) {
            case CS.PAY_WAY_CODE.WX_JSAPI -> ApiResBuilder.buildSuccess(WxJsapiOrderRS.class);
            case CS.PAY_WAY_CODE.WX_LITE -> ApiResBuilder.buildSuccess(WxLiteOrderRS.class);
            case CS.PAY_WAY_CODE.WX_BAR -> ApiResBuilder.buildSuccess(WxBarOrderRS.class);
            case CS.PAY_WAY_CODE.ALI_JSAPI -> ApiResBuilder.buildSuccess(AliJsapiOrderRS.class);
            case CS.PAY_WAY_CODE.ALI_QR -> ApiResBuilder.buildSuccess(AliQrOrderRS.class);
            case CS.PAY_WAY_CODE.ALI_BAR -> ApiResBuilder.buildSuccess(AliBarOrderRS.class);
            default -> throw new BizException("不支持的斗拱支付方式");
        };
    }
    static void populatePayData(UnifiedOrderRS response, JSONObject data) {
        if (response instanceof AliQrOrderRS rs) {
            if (StringUtils.isBlank(data.getString("qr_code"))) throw new IllegalArgumentException("斗拱未返回二维码");
            rs.setCodeUrl(data.getString("qr_code"));
        } else {
            String info = data.getString("pay_info");
            if (StringUtils.isBlank(info)) throw new IllegalArgumentException("斗拱未返回支付参数");
            if (response instanceof WxJsapiOrderRS rs) rs.setPayInfo(info);
            if (response instanceof WxLiteOrderRS rs) rs.setPayInfo(info);
            if (response instanceof AliJsapiOrderRS rs) {
                JSONObject pay = JSONObject.parseObject(info);
                String tradeNo = StringUtils.firstNonBlank(pay.getString("tradeNO"), pay.getString("trade_no"), pay.getString("tradeNo"));
                if (StringUtils.isBlank(tradeNo)) throw new IllegalArgumentException("斗拱未返回支付宝交易号");
                rs.setAlipayTradeNo(tradeNo);
            }
        }
    }
}
