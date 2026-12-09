package com.jeequan.jeepay.pay.applyment;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
public class ApplymentNotifyController {
    private final HuifupayApplymentNotifyService service;
    public ApplymentNotifyController(HuifupayApplymentNotifyService service) { this.service=service; }
    /** 商户配置类通知是 data，交易通知才是 resp_data。 */
    @PostMapping(value="/api/applyments/notify/huifupay", consumes=MediaType.APPLICATION_FORM_URLENCODED_VALUE, produces=MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> receive(@RequestParam String data,@RequestParam String sign) {
        try {return ResponseEntity.ok(service.receive(data,sign));}
        catch(SecurityException | IllegalArgumentException | com.alibaba.fastjson.JSONException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("INVALID_NOTIFY");
        }
        catch(Exception ex) {return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body("RETRY_LATER");}
    }
}
