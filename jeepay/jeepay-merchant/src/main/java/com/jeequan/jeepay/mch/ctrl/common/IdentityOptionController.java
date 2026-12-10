package com.jeequan.jeepay.mch.ctrl.common;

import com.jeequan.jeepay.mch.ctrl.CommonCtrl;
import com.jeequan.jeepay.core.model.ApiRes;
import com.jeequan.jeepay.service.impl.IdentityOptionService;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;

@RestController
@RequestMapping("/api/selectOptions")
public class IdentityOptionController extends CommonCtrl {
    private final IdentityOptionService service;
    public IdentityOptionController(IdentityOptionService service) { this.service=service; }
    @GetMapping
    @PreAuthorize("hasAnyAuthority('ENT_COMPLAINT_LIST','ENT_COMPLAINT_SYNC','ENT_MCH_LIST','ENT_MCH_APP_LIST','ENT_MCH_APP_ADD','ENT_MCH_APP_EDIT','ENT_ORDER_LIST','ENT_REFUND_LIST','ENT_TRANSFER_ORDER_LIST','ENT_NOTIFY_LIST','ENT_MCH_APPLYMENT_LIST','ENT_MCH_APPLYMENT_ADD','ENT_MCH_APPLYMENT_EDIT','ENT_DIVISION_RECORD_LIST','ENT_DIVISION_RECEIVER_LIST','ENT_PAY_TEST','ENT_MCH_PAY_TEST','ENT_MCH_TRANSFER')")
    public ResponseEntity<ApiRes> search(@RequestParam String kind,@RequestParam(defaultValue="") String search,@RequestParam(required=false) String mchNo,@RequestParam(defaultValue="false") boolean activeOnly,@RequestParam(required=false) String exact,@RequestParam(defaultValue="1") int pageNumber) {
        if(!"MCH".equals(getCurrentUser().getSysUser().getSysType()))throw new com.jeequan.jeepay.core.exception.BizException("登录系统不匹配");
        String owner=getCurrentMchNo();if(owner==null||owner.isBlank())throw new com.jeequan.jeepay.core.exception.BizException("商户身份无效");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiRes.ok(service.search(kind,search,mchNo,owner,activeOnly,exact,pageNumber)));
    }
}
