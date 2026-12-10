package com.jeequan.jeepay.core.model.params.huifupay;

import com.alibaba.fastjson.JSONObject;
import com.jeequan.jeepay.core.model.params.IsvParams;
import com.jeequan.jeepay.core.utils.StringKit;
import lombok.Data;
import lombok.ToString;
import org.apache.commons.lang3.StringUtils;

/** 汇付斗拱服务商参数；密钥为 PKCS#8 私钥 / X.509 公钥。 */
@Data
public class HuifupayIsvParams extends IsvParams {
    private String sysId;
    private String productId;
    @ToString.Exclude private String privateKey;
    @ToString.Exclude private String huifuPublicKey;
    private String gatewayUrl;
    /** 商户自助进件的渠道开通费率，百分比；区别于平台支付通道费率。 */
    private String applymentAliFeeRate;
    private String applymentWxFeeRate;

    @Override
    public String deSenData() {
        JSONObject data = (JSONObject) JSONObject.toJSON(this);
        if (StringUtils.isNotBlank(privateKey)) {
            data.put("privateKey", StringKit.str2Star(privateKey, 4, 4, 6));
        }
        return data.toJSONString();
    }
}
