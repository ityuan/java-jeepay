package com.jeequan.jeepay.pay.channel.huifupay;

import java.io.IOException;

/** 不保留 HTTP 错误正文或请求内容，避免敏感信息进入异常日志。 */
public final class HuifupayHttpException extends IOException {
    private final int status;
    public HuifupayHttpException(int status) { super("汇付 HTTP 状态异常: " + status); this.status = status; }
    public int status() { return status; }
}
