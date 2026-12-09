package com.jeequan.jeepay.pay.applyment;

import com.jeequan.jeepay.pay.channel.huifupay.HuifupayHttpException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpTimeoutException;
import java.security.spec.InvalidKeySpecException;
import javax.net.ssl.SSLHandshakeException;
import static org.junit.jupiter.api.Assertions.*;

class ApplymentFailureDiagnosticsTest {
    @Test void distinguishesTransportSigningPersistenceAndRuntimeWithoutReadingSensitiveMessages() {
        String sensitive = "SECRET 身份证 110101199001010011";
        Exception[] errors = {new HuifupayHttpException(500), new HttpTimeoutException(sensitive), new SSLHandshakeException(sensitive), new ConnectException(sensitive), new IOException(sensitive), new InvalidKeySpecException(sensitive), new DataIntegrityViolationException(sensitive), new NullPointerException(sensitive)};
        String[] codes = {"HF_HTTP_500", "HF_TIMEOUT", "HF_TLS_ERROR", "HF_CONNECT_ERROR", "HF_IO_ERROR", "LOCAL_SIGNING_ERROR", "LOCAL_PERSISTENCE_ERROR", "LOCAL_RUNTIME_ERROR"};
        for (int i=0;i<errors.length;i++) { assertEquals(codes[i], ApplymentFailureDiagnostics.code(errors[i])); assertFalse(ApplymentFailureDiagnostics.code(errors[i]).contains(sensitive)); }
    }
}
