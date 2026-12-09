package com.jeequan.jeepay.pay.applyment;

import com.jeequan.jeepay.core.exception.BizException;
import com.jeequan.jeepay.pay.channel.huifupay.*;
import org.springframework.dao.DataAccessException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpTimeoutException;
import java.security.GeneralSecurityException;
import javax.net.ssl.SSLException;

/** 按异常类型分类，不读取可能包含证件、SQL 参数或原始响应的 message/cause。 */
final class ApplymentFailureDiagnostics {
    private ApplymentFailureDiagnostics() {}
    static String code(Exception error) {
        if (error instanceof HuifupayResponseException response) return response.taskErrorCode();
        if (error instanceof HuifupayHttpException http) return "HF_HTTP_" + http.status();
        if (error instanceof HttpTimeoutException) return "HF_TIMEOUT";
        if (error instanceof SSLException) return "HF_TLS_ERROR";
        if (error instanceof ConnectException) return "HF_CONNECT_ERROR";
        if (error instanceof IOException) return "HF_IO_ERROR";
        if (error instanceof GeneralSecurityException) return "LOCAL_SIGNING_ERROR";
        if (error instanceof DataAccessException) return "LOCAL_PERSISTENCE_ERROR";
        if (error instanceof BizException) return "LOCAL_CONFIG_ERROR";
        if (error instanceof SecurityException) return "VERIFY_OR_IDENTITY_FAILED";
        return "LOCAL_RUNTIME_ERROR";
    }
}
