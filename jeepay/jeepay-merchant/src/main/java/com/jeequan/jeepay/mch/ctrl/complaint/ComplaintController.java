package com.jeequan.jeepay.mch.ctrl.complaint;

import com.alibaba.fastjson.JSONObject;
import com.jeequan.jeepay.mch.ctrl.CommonCtrl;
import com.jeequan.jeepay.core.model.ApiRes;
import com.jeequan.jeepay.core.model.complaint.ComplaintActor;
import com.jeequan.jeepay.service.impl.complaint.ComplaintService;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.*;

/** 不使用记录完整客诉正文的通用 MethodLog，操作由客诉记录审计。 */
@RestController @RequestMapping("/api/mch/complaints")
public class ComplaintController extends CommonCtrl {
    private final ComplaintService service;
    public ComplaintController(ComplaintService service){this.service=service;}
    private ComplaintActor actor(){var u=getCurrentUser().getSysUser();if(!"MCH".equals(u.getSysType())||getCurrentMchNo()==null)throw new com.jeequan.jeepay.core.exception.BizException("商户身份无效");
        return new ComplaintActor("MCH",u.getSysUserId(),getCurrentMchNo());}
    @ModelAttribute public void noCache(jakarta.servlet.http.HttpServletResponse response){response.setHeader("Cache-Control","no-store");}
    @GetMapping @PreAuthorize("hasAuthority('ENT_COMPLAINT_LIST')")
    public ApiRes list(@RequestParam Map<String,String> filters){return ApiRes.ok(service.list(actor(),new JSONObject(new HashMap<String,Object>(filters))));}
    @GetMapping("/options") @PreAuthorize("hasAuthority('ENT_COMPLAINT_LIST')")
    public ApiRes options(){return ApiRes.ok(service.options(actor()));}
    @GetMapping("/{id}") @PreAuthorize("hasAuthority('ENT_COMPLAINT_VIEW')")
    public ApiRes detail(@PathVariable long id){return ApiRes.ok(service.detail(id,actor()));}
    @GetMapping("/tasks/{id}") @PreAuthorize("hasAnyAuthority('ENT_COMPLAINT_SYNC','ENT_COMPLAINT_HANDLE','ENT_COMPLAINT_VIEW')")
    public ApiRes task(@PathVariable long id){return ApiRes.ok(service.task(id,actor()));}
    @PostMapping("/sync") @PreAuthorize("hasAuthority('ENT_COMPLAINT_SYNC')")
    public ApiRes sync(@RequestBody JSONObject data){return ApiRes.ok(service.sync(data,actor()));}
    @PostMapping("/{id}/query") @PreAuthorize("hasAuthority('ENT_COMPLAINT_VIEW')")
    public ApiRes query(@PathVariable long id,@RequestBody JSONObject data){return ApiRes.ok(service.command(id,"QUERY",data,actor()));}
    @PostMapping("/{id}/history") @PreAuthorize("hasAuthority('ENT_COMPLAINT_VIEW')")
    public ApiRes history(@PathVariable long id,@RequestBody JSONObject data){return ApiRes.ok(service.command(id,"HISTORY",data,actor()));}
    @PostMapping("/{id}/picture") @PreAuthorize("hasAuthority('ENT_COMPLAINT_VIEW')")
    public ApiRes picture(@PathVariable long id,@RequestBody JSONObject data){return ApiRes.ok(service.command(id,"PICTURE",data,actor()));}
    @PostMapping("/{id}/reply") @PreAuthorize("hasAuthority('ENT_COMPLAINT_HANDLE')")
    public ApiRes reply(@PathVariable long id,@RequestBody JSONObject data){return ApiRes.ok(service.command(id,"REPLY",data,actor()));}
    @PostMapping("/{id}/refundFeedback") @PreAuthorize("hasAuthority('ENT_COMPLAINT_HANDLE')")
    public ApiRes refund(@PathVariable long id,@RequestBody JSONObject data){return ApiRes.ok(service.command(id,"REFUND_FEEDBACK",data,actor()));}
    @PostMapping("/{id}/complete") @PreAuthorize("hasAuthority('ENT_COMPLAINT_HANDLE')")
    public ApiRes complete(@PathVariable long id,@RequestBody JSONObject data){return ApiRes.ok(service.command(id,"COMPLETE",data,actor()));}
    @PostMapping("/{id}/local") @PreAuthorize("hasAuthority('ENT_COMPLAINT_HANDLE')")
    public ApiRes local(@PathVariable long id,@RequestBody JSONObject data){return ApiRes.ok(service.local(id,data,actor(),false));}
    @PostMapping("/{id}/resolveUnknown") @PreAuthorize("hasAuthority('ENT_COMPLAINT_HANDLE')")
    public ApiRes resolve(@PathVariable long id,@RequestBody JSONObject data){return ApiRes.ok(service.resolveUnknown(id,data,actor()));}
    @GetMapping("/assignees") @PreAuthorize("hasAuthority('ENT_COMPLAINT_ASSIGN')")
    public ApiRes assignees(){return ApiRes.ok(service.assignees(actor()));}
    @PostMapping("/{id}/assign") @PreAuthorize("hasAuthority('ENT_COMPLAINT_ASSIGN')")
    public ApiRes assign(@PathVariable long id,@RequestBody JSONObject data){return ApiRes.ok(service.local(id,data,actor(),true));}
    @PostMapping("/{id}/attachments") @PreAuthorize("hasAuthority('ENT_COMPLAINT_HANDLE')")
    public ApiRes upload(@PathVariable long id,@RequestParam String requestKey,@RequestParam MultipartFile file)throws Exception{
        if(file.getSize()>2*1024*1024)throw new com.jeequan.jeepay.core.exception.BizException("图片不能超过 2MB");
        JSONObject p=new JSONObject();p.put("requestKey",requestKey);return ApiRes.ok(service.upload(id,file.getBytes(),p,actor()));
    }
    @GetMapping("/{id}/attachments/{file}") @PreAuthorize("hasAuthority('ENT_COMPLAINT_VIEW')")
    public ResponseEntity<byte[]> attachment(@PathVariable long id,@PathVariable long file){
        JSONObject a=service.attachment(id,file,actor());byte[] bytes=Base64.getDecoder().decode(service.plain(a.getString("payloadCipher"),"complaint-attachment:"+file).getString("bytes"));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff").contentType(MediaType.parseMediaType(a.getString("mediaType"))).body(bytes);
    }
}
