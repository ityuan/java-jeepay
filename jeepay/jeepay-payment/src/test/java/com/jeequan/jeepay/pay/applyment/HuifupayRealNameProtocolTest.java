package com.jeequan.jeepay.pay.applyment;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.exception.BizException;
import com.jeequan.jeepay.core.model.applyment.HuifupayRealNameSchema;
import com.jeequan.jeepay.service.impl.applyment.ApplymentRealNameService;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class HuifupayRealNameProtocolTest {
    @Test void wxQrAcceptsOnlyBoundedPngOrJpegAndAliQrOnlyTrustedHttps() throws Exception {
        var bytes=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2,2,java.awt.image.BufferedImage.TYPE_INT_RGB),"png",bytes);
        String base64=Base64.getEncoder().encodeToString(bytes.toByteArray());
        assertEquals("data:image/png;base64,"+base64,ApplymentRealNameService.wxImage(base64));
        assertEquals("data:image/png;base64,"+base64,ApplymentRealNameService.wxImage("data:image/png;base64,"+base64));
        var jpeg=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2,2,java.awt.image.BufferedImage.TYPE_INT_RGB),"jpeg",jpeg);
        String jpeg64=Base64.getEncoder().encodeToString(jpeg.toByteArray());
        assertEquals("data:image/jpeg;base64,"+jpeg64,ApplymentRealNameService.wxImage(jpeg64));
        assertEquals("data:image/jpeg;base64,"+jpeg64,ApplymentRealNameService.wxImage("data:image/jpg;base64,"+jpeg64));
        assertNull(ApplymentRealNameService.wxImage("<img src=x onerror=evil()>"));
        assertNull(ApplymentRealNameService.wxImage(Base64.getEncoder().encodeToString("<svg/>".getBytes())));
        byte[] huge=bytes.toByteArray();java.nio.ByteBuffer.wrap(huge).putInt(16,100000);
        assertNull(ApplymentRealNameService.wxImage(Base64.getEncoder().encodeToString(huge)));
        assertEquals("https://mobilecodec.alipay.com/show.htm?code=test",ApplymentRealNameService.aliUrl("https://mobilecodec.alipay.com/show.htm?code=test"));
        for(String url:List.of("javascript:alert(1)","http://mobilecodec.alipay.com/", "https://alipay.com.evil.test/", "https://user@alipay.com/", "https://alipay.com:8443/"))assertNull(ApplymentRealNameService.aliUrl(url));
    }
    @Test void channelSceneConversionAndAutoFlagDoNotEnableDuplicateOrAuthorizedApplications() {
        assertEquals("01",ApplymentRealNameService.realNameScene("WX","12"));assertEquals("02",ApplymentRealNameService.realNameScene("WX","2"));
        assertEquals("2",ApplymentRealNameService.realNameScene("ALI","2"));
        var record=JSON.parseObject("{\"channel\":\"WX\",\"pay_scene\":\"01\",\"payScene\":\"01\",\"autoApply\":\"Y\",\"state\":\"AUTO_PENDING\"}");
        assertFalse(ApplymentRealNameService.canApply(record));record.put("state","NOT_APPLIED");assertFalse(ApplymentRealNameService.canApply(record));
        record.put("autoApply","N");assertTrue(ApplymentRealNameService.canApply(record));
        record.put("pendingTaskId",1);assertFalse(ApplymentRealNameService.canApply(record));record.remove("pendingTaskId");
        record.put("state","REJECTED");assertTrue(ApplymentRealNameService.canApply(record));record.put("authorizeState","1");assertFalse(ApplymentRealNameService.canApply(record));
        assertEquals("PASSED",ApplymentRealNameService.state("APPLYMENT_STATE_PASSED"));assertEquals("PASSED",ApplymentRealNameService.state("AUDIT_PASS"));
        assertEquals("UNKNOWN",ApplymentRealNameService.state("future-status"));
    }
    @Test void independentSchemaRejectsRoutingOverrideAndForeignMaterialAndPreservesNestedJsonContract() {
        var params=JSON.parseObject("{\"contact_person_info\":{\"id_card_number\":\"123456789012345678\"}}");
        var result=HuifupayRealNameSchema.normalize("ALI",params,x->x);
        assertInstanceOf(String.class,result.get("contact_person_info"));
        assertEquals("123456789012345678",JSON.parseObject(result.getString("contact_person_info")).getString("id_card_number"));
        assertInstanceOf(JSONObject.class,params.get("contact_person_info"));
        for(String key:List.of("huifu_id","sys_id","product_id","pay_channel_id","req_seq_id")) {
            var bad=JSON.parseObject(params.toJSONString());bad.put(key,"override");
            assertThrows(BizException.class,()->HuifupayRealNameSchema.normalize("ALI",bad,x->x));
        }
        assertThrows(BizException.class,()->HuifupayRealNameSchema.normalize("ALI",JSON.parseObject("{\"contact_person_info\":\"{}\"}"),x->x));
        var wx=JSON.parseObject("{\"name\":\"test\",\"mobile\":\"13800000000\",\"id_card_number\":\"123456789012345678\",\"contact_type\":\"LEGAL\",\"identification_front_copy\":\"foreign-file\"}");
        assertThrows(BizException.class,()->HuifupayRealNameSchema.normalize("WX",wx,x->{throw new BizException("foreign material");}));
    }
}
