package com.jeequan.jeepay.core.model.params.huifupay;

import com.jeequan.jeepay.core.model.params.IsvsubMchParams;
import lombok.Data;

/** 已在斗拱进件并开通业务的直属特约商户。 */
@Data
public class HuifupayIsvsubMchParams extends IsvsubMchParams {
    private String huifuId;
    private String wxAppId;
    /** 自有收银台网页授权使用，不是微信支付 API 密钥；只在服务端使用。 */
    @lombok.ToString.Exclude private String wxAppSecret;
    private String wxLiteAppId;
    /** 按斗拱终端备案要求填写的 JSON 对象字符串。 */
    private String terminalDeviceData;
}
