package com.jeequan.jeepay.core.model.applyment;

/** 由各端登录上下文构造，mchNo 为空仅表示运营端。禁止从请求体绑定。 */
public record ApplymentActor(String sysType, Long userId, String mchNo) {
    public boolean manager() { return "MGR".equals(sysType) && mchNo == null; }
}
