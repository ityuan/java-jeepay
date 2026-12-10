package com.jeequan.jeepay.core.model.complaint;

/** 身份只能由已认证的控制器构造。 */
public record ComplaintActor(String sysType, Long userId, String mchNo) {
    public ComplaintActor {
        if (!("MGR".equals(sysType) && mchNo == null) && !("MCH".equals(sysType) && mchNo != null && !mchNo.isBlank()))
            throw new IllegalArgumentException("客诉身份无效");
    }
    public boolean manager() { return "MGR".equals(sysType); }
}
