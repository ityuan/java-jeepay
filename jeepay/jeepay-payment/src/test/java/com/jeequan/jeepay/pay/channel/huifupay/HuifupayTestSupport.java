package com.jeequan.jeepay.pay.channel.huifupay;

import com.alibaba.fastjson.JSONObject;
import com.jeequan.jeepay.core.constants.CS;
import com.jeequan.jeepay.core.entity.*;
import com.jeequan.jeepay.core.model.params.huifupay.*;
import com.jeequan.jeepay.pay.model.*;
import java.security.*;
import java.time.Instant;
import java.util.*;

final class HuifupayTestSupport {
    static final Date CREATED = Date.from(Instant.parse("2026-12-07T16:01:00Z"));
    static String[] keys() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA"); generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        return new String[]{Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded()), Base64.getEncoder().encodeToString(pair.getPublic().getEncoded())};
    }
    static HuifupayConfig config(String[] keys) {
        HuifupayIsvParams isv = new HuifupayIsvParams();
        isv.setSysId("isv-1"); isv.setProductId("product-1"); isv.setPrivateKey(keys[0]); isv.setHuifuPublicKey(keys[1]);
        HuifupayIsvsubMchParams mch = new HuifupayIsvsubMchParams();
        mch.setHuifuId("merchant-1"); mch.setWxAppId("wx-public"); mch.setWxLiteAppId("wx-mini");
        return new HuifupayConfig(isv, mch);
    }
    static MchAppConfigContext context(HuifupayConfig config) {
        MchAppConfigContext context = new MchAppConfigContext();
        context.setMchType(CS.MCH_TYPE_ISVSUB); context.setMchNo("M1"); context.setAppId("APP1");
        IsvConfigContext isv = new IsvConfigContext(); isv.getIsvParamsMap().put(CS.IF_CODE.HUIFUPAY, config.isv());
        context.setIsvConfigContext(isv); context.getIsvsubMchParamsMap().put(CS.IF_CODE.HUIFUPAY, config.mch());
        return context;
    }
    static PayOrder order(String way) {
        PayOrder order = new PayOrder(); order.setPayOrderId("P1"); order.setWayCode(way); order.setAmount(101L);
        order.setCurrency("cny"); order.setSubject("测试商品"); order.setCreatedAt(CREATED); order.setIfCode(CS.IF_CODE.HUIFUPAY);
        return order;
    }
    static RefundOrder refund() {
        RefundOrder refund = new RefundOrder(); refund.setRefundOrderId("R1"); refund.setPayOrderId("P1");
        refund.setCreatedAt(CREATED); refund.setRefundAmount(50L); refund.setIfCode(CS.IF_CODE.HUIFUPAY); return refund;
    }
    static JSONObject response(String id, String status, boolean query, boolean refund) {
        JSONObject data = new JSONObject(); data.put("resp_code", "00000000"); data.put("resp_desc", "受理成功");
        data.put("huifu_id", "merchant-1"); data.put(query ? "org_req_seq_id" : "req_seq_id", id);
        data.put(query ? "org_req_date" : "req_date", "20261208");
        data.put(refund ? "ord_amt" : "trans_amt", refund ? "0.50" : "1.01");
        data.put("trans_stat", status); data.put(query ? "org_hf_seq_id" : "hf_seq_id", "HF-"+id);
        return data;
    }
}
