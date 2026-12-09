package com.jeequan.jeepay.pay.channel.huifupay;

import com.jeequan.jeepay.core.constants.CS;
import com.jeequan.jeepay.core.exception.BizException;
import com.jeequan.jeepay.core.model.params.huifupay.*;
import com.jeequan.jeepay.pay.model.MchAppConfigContext;
import org.apache.commons.lang3.StringUtils;

record HuifupayConfig(HuifupayIsvParams isv, HuifupayIsvsubMchParams mch) {
    static HuifupayConfig from(MchAppConfigContext context) {
        if (context == null || !Byte.valueOf(CS.MCH_TYPE_ISVSUB).equals(context.getMchType())
                || context.getIsvConfigContext() == null) {
            throw new BizException("汇付斗拱仅支持服务商特约商户模式");
        }
        HuifupayIsvParams isv = context.getIsvConfigContext().getIsvParamsByIfCode(CS.IF_CODE.HUIFUPAY, HuifupayIsvParams.class);
        HuifupayIsvsubMchParams mch = context.getIsvsubMchParamsByIfCode(CS.IF_CODE.HUIFUPAY, HuifupayIsvsubMchParams.class);
        if (isv == null || mch == null || StringUtils.isAnyBlank(isv.getSysId(), isv.getProductId(),
                isv.getPrivateKey(), isv.getHuifuPublicKey(), mch.getHuifuId())) {
            throw new BizException("请完整配置汇付斗拱服务商及特约商户参数");
        }
        return new HuifupayConfig(isv, mch);
    }
}
