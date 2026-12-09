package com.jeequan.jeepay.core.model.params.huifupay;

import com.jeequan.jeepay.core.model.params.IsvsubMchParams;
import lombok.Data;

/** 已在斗拱进件并开通业务的直属特约商户。 */
@Data
public class HuifupayIsvsubMchParams extends IsvsubMchParams {
    private String huifuId;
    private String wxAppId;
    private String wxLiteAppId;
    /** 按斗拱终端备案要求填写的 JSON 对象字符串。 */
    private String terminalDeviceData;
}
