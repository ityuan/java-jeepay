package com.jeequan.jeepay.pay.applyment;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.model.applyment.*;
import com.jeequan.jeepay.core.model.params.huifupay.HuifupayIsvParams;
import com.jeequan.jeepay.pay.channel.huifupay.*;
import org.junit.jupiter.api.Test;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class HuifupayApplymentProtocolTest {
    @Test void openedWechatDoesNotImplyApplicationApprovedOrContractsSigned() {
        var data=JSON.parseObject("{\"apply_status\":\"P\",\"wx_conf_result_list\":[{\"wx_conf_status\":\"S\",\"real_name_applyment_stat\":\"APPLYMENT_STATE_FREEZED\",\"real_name_applyment_desc\":\"该主体已完成注册，请联系管理员授权\"}],\"agreement_info_list\":[{\"agreement_type\":\"0\",\"agreement_name\":\"账户使用承诺书\",\"con_stat\":\"3\"},{\"agreement_type\":\"0\",\"agreement_name\":\"入网协议\",\"con_stat\":\"3\",\"agreement_link\":\"javascript:alert(1)\"}]}");
        var state=HuifupayApplymentAdapter.status(data);
        assertEquals("REVIEWING",state.getString("auditState"));
        assertEquals("OPENED",state.getJSONObject("products").getString("WX"));
        assertEquals("PROCESSING",state.getString("signState"));
        assertEquals(2,state.getJSONArray("agreements").size());
        assertEquals("PENDING",state.getJSONArray("agreements").getJSONObject(0).getString("state"));
        assertNull(state.getJSONArray("agreements").getJSONObject(1).getString("link"));
        assertTrue(state.getJSONObject("realNameReasons").getJSONArray("WX").getString(0).contains("管理员授权"));
        for(String contracts:List.of("[{\"agreement_type\":\"0\",\"con_stat\":\"8\"},{\"agreement_type\":\"0\",\"con_stat\":\"3\"}]", "[{\"agreement_type\":\"0\",\"con_stat\":\"3\"},{\"agreement_type\":\"0\",\"con_stat\":\"8\"}]")) {
            data.put("agreement_info_list",contracts);
            assertEquals("FAILED",HuifupayApplymentAdapter.status(data).getString("signState"));
        }
    }
    @Test void transientNotificationStorageFailureRequestsProviderRetry() {
        var service=org.mockito.Mockito.mock(HuifupayApplymentNotifyService.class);
        var controller=new ApplymentNotifyController(service);
        org.mockito.Mockito.when(service.receive("data","sign")).thenThrow(new org.springframework.dao.DataAccessResourceFailureException("test outage"));
        assertEquals(503,controller.receive("data","sign").getStatusCode().value());
        org.mockito.Mockito.when(service.receive("invalid","sign")).thenThrow(new SecurityException("invalid"));
        assertEquals(400,controller.receive("invalid","sign").getStatusCode().value());
    }
    @Test void productsAndContractAreIndependentAndUnknownNeverMeansReady() {
        var data=JSON.parseObject("{\"apply_status\":\"Y\",\"wx_conf_result_list\":\"[{\\\"wx_conf_status\\\":\\\"S\\\"}]\",\"ali_conf_result_list\":[{\"ali_conf_status\":\"P\"}],\"agreement_info_list\":[{\"agreement_type\":\"0\",\"con_stat\":\"3\",\"agreement_link\":\"https://sign.huifu.com/contract\"}]}");
        var state=HuifupayApplymentAdapter.status(data);
        assertEquals("APPROVED",state.getString("auditState"));assertEquals("PROCESSING",state.getString("signState"));
        assertEquals("OPENED",state.getJSONObject("products").getString("WX"));assertEquals("PENDING",state.getJSONObject("products").getString("ALI"));
        assertEquals(1,state.getJSONArray("signLinks").size());
        data.put("ali_conf_result_list",JSON.parseArray("[{\"ali_conf_status\":\"P\",\"real_name_applyment_stat\":\"CONTACT_CONFIRM\",\"qrcode_data\":\"https://qr.alipay.com/test\"}]"));
        var confirmation=HuifupayApplymentAdapter.status(data);
        assertEquals("CONTACT_CONFIRM",confirmation.getJSONObject("realNameStates").getJSONArray("ALI").getString(0));
        assertEquals("https://qr.alipay.com/test",confirmation.getJSONArray("confirmLinks").getString(0));
        data.put("agreement_info_list",JSON.parseArray("[{\"agreement_type\":\"0\",\"con_stat\":\"5\"}]"));
        assertEquals("SIGNED",HuifupayApplymentAdapter.status(data).getString("signState"));
        assertEquals("UNKNOWN",HuifupayApplymentAdapter.status(new JSONObject()).getString("signState"));
        assertNull(HuifupayApplymentAdapter.safeLink("javascript:alert(1)"));
        assertNull(HuifupayApplymentAdapter.safeLink("https://huifu.com.attacker.example/"));
    }
    @Test void imageSniffingRejectsExecutableOrDisguisedFiles() throws Exception {
        assertThrows(RuntimeException.class,()->ApplymentImages.mediaType("<script>malicious</script>".getBytes(StandardCharsets.UTF_8)));
        var bytes=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2,2,java.awt.image.BufferedImage.TYPE_INT_RGB),"png",bytes);
        assertEquals("image/png",ApplymentImages.mediaType(bytes.toByteArray()));
    }
    @Test void configurationMetadataRejectsWrongJsonShapeAndRetainsGenericWayCodes() {
        var invalid=JSON.parseObject("{\"agreement_info\":\"[]\"}");
        assertThrows(RuntimeException.class,()->HuifupayApplymentSchema.normalize("BUSINESS",invalid,false));
        assertTrue(HuifupayApplymentSchema.schema().getJSONArray("ENT").stream().anyMatch(f->((JSONObject)f).getString("name").equals("license_pic")));
        assertEquals("huifupay-form-v1",HuifupayApplymentSchema.VERSION);
    }
    @Test void multipartIncludesSignedDataAndFileBytesAndVerifiesResponse() throws Exception {
        var gen=KeyPairGenerator.getInstance("RSA");gen.initialize(2048);var pair=gen.generateKeyPair();
        String privateKey=Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded()),publicKey=Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
        var cfg=new HuifupayIsvParams();cfg.setSysId("test-isv");cfg.setProductId("test-product");cfg.setPrivateKey(privateKey);cfg.setHuifuPublicKey(publicKey);
        var result=JSON.parseObject("{\"resp_code\":\"00000000\",\"file_id\":\"FILE-TEST\"}");
        var envelope=new JSONObject();envelope.put("data",result);envelope.put("sign",HuifupaySignUtils.sign(result.toJSONString(),privateKey));
        var data=JSON.parseObject("{\"req_seq_id\":\"T1\",\"req_date\":\"20261208\",\"file_type\":\"F07\"}");
        var client=new HuifupayClient() {
            @Override protected String sendMultipart(URI uri,String boundary,byte[] bytes) {
                assertEquals("/v2/supplementary/picture",uri.getPath());
                String body=new String(bytes,StandardCharsets.UTF_8);
                assertTrue(body.contains("name=\"file\"; filename=\"material.png\""));
                assertTrue(body.contains("name=\"data\""));assertFalse(body.contains("name=\"sign\""));assertTrue(body.contains("test-bytes"));
                return envelope.toJSONString();
            }
        };
        assertEquals("FILE-TEST",client.picture(cfg,data,"test-bytes".getBytes(StandardCharsets.UTF_8),"image/png").getString("file_id"));
        envelope.put("sign","invalid");assertThrows(SecurityException.class,()->client.picture(cfg,data,"test-bytes".getBytes(StandardCharsets.UTF_8),"image/png"));
    }
    @Test void unionRatesAreTakenFromProviderAndIncludedInTheSignedBusinessRequest() throws Exception {
        var gen=KeyPairGenerator.getInstance("RSA");gen.initialize(2048);var pair=gen.generateKeyPair();
        String privateKey=Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded());
        String publicKey=Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
        var cfg=new HuifupayIsvParams();cfg.setSysId("test-isv");cfg.setProductId("test-product");cfg.setPrivateKey(privateKey);cfg.setHuifuPublicKey(publicKey);
        cfg.setApplymentUnionDebitFeeRate("0.38");cfg.setApplymentUnionCreditFeeRateUp("0.6");cfg.setApplymentUnionCreditFeeRateDown("0.60");
        var response=JSON.parseObject("{\"resp_code\":\"00000000\"}");
        var envelope=new JSONObject();envelope.put("data",response);envelope.put("sign",HuifupaySignUtils.sign(response.toJSONString(),privateKey));
        var client=new HuifupayClient(){@Override protected String send(URI uri,String json) {
            var sent=JSON.parseObject(json);var data=sent.getJSONObject("data");
            assertTrue(HuifupaySignUtils.verifyResponse(data.toJSONString(),sent.getString("sign"),publicKey));
            assertEquals("Y",data.getString("half_pay_host_flag"));
            assertInstanceOf(String.class,data.get("union_conf_list"));
            var union=JSON.parseArray(data.getString("union_conf_list"));assertEquals(1,union.size());
            assertEquals(Set.of("debit_fee_rate","credit_fee_rate_up","credit_fee_rate_down"),union.getJSONObject(0).keySet());
            assertEquals("0.38",union.getJSONObject(0).getString("debit_fee_rate"));assertEquals("0.60",union.getJSONObject(0).getString("credit_fee_rate_up"));
            return envelope.toJSONString();
        }};
        var original=JSON.parseObject("{\"union_conf_list\":\"[{\\\"debit_fee_rate\\\":\\\"99.99\\\"}]\"}");
        String before=original.toJSONString();
        for(String path:List.of("/v2/merchant/busi/open","/v2/merchant/busi/modify"))client.post(cfg,path,original);
        assertEquals(before,original.toJSONString());
        cfg.setApplymentUnionDebitFeeRate(null);
        assertThrows(com.jeequan.jeepay.core.exception.BizException.class,()->client.post(cfg,"/v2/merchant/busi/open",original));
    }

}
