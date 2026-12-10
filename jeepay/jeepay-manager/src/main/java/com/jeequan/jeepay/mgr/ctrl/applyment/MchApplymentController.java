package com.jeequan.jeepay.mgr.ctrl.applyment;

import com.alibaba.fastjson.JSONObject;
import com.jeequan.jeepay.mgr.ctrl.CommonCtrl;
import com.jeequan.jeepay.mgr.service.ApplymentReviewAccess;
import com.jeequan.jeepay.core.model.ApiRes;
import com.jeequan.jeepay.core.model.applyment.*;
import com.jeequan.jeepay.service.impl.applyment.*;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.*;

/** 敏感接口通过专用审计记录摘要，不使用会记录完整请求资料的 MethodLog。 */
@RestController
@RequestMapping("/api/mchApplyments")
public class MchApplymentController extends CommonCtrl {
    private final MchApplymentService service;
    private final ApplymentConfigService configs;
    private final ApplymentRealNameService realNames;
    @org.springframework.beans.factory.annotation.Autowired private ApplymentReviewAccess reviewAccess;
    public MchApplymentController(MchApplymentService service, ApplymentConfigService configs, ApplymentRealNameService realNames) {this.service=service;this.configs=configs;this.realNames=realNames;}
    private ApplymentActor actor() {
        var user=getCurrentUser().getSysUser();
        if(!"MGR".equals(user.getSysType()))throw new com.jeequan.jeepay.core.exception.BizException("登录系统与进件操作不匹配");
        return new ApplymentActor("MGR", user.getSysUserId(), null);
    }
    @GetMapping
    @PreAuthorize("hasAuthority('ENT_MCH_APPLYMENT_LIST')")
    public ApiRes list(@RequestParam(defaultValue="1") int pageNumber,@RequestParam Map<String,String> filters) {return ApiRes.ok(service.list(actor(),pageNumber,new JSONObject(new java.util.HashMap<String,Object>(filters))));}
    @GetMapping("/reviewAccess")
    @PreAuthorize("hasAnyAuthority('ENT_MCH_APPLYMENT_LIST','ENT_MCH_APPLYMENT_VIEW') or @applymentReviewAccess.allowed()")
    public ResponseEntity<ApiRes> reviewAccess() {
        JSONObject result=new JSONObject();result.put("canReview",reviewAccess.allowed());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiRes.ok(result));
    }
    @GetMapping("/availableApps")
    @PreAuthorize("hasAnyAuthority('ENT_MCH_APPLYMENT_LIST','ENT_MCH_APPLYMENT_ADD')")
    public ApiRes apps(@RequestParam(defaultValue="") String search) {return ApiRes.ok(service.apps(actor(),search));}
    @GetMapping("/schema")
    @PreAuthorize("hasAnyAuthority('ENT_MCH_APPLYMENT_LIST','ENT_MCH_APPLYMENT_ADD','ENT_MCH_APPLYMENT_EDIT') or @applymentReviewAccess.allowed()")
    public ApiRes schema(@RequestParam(defaultValue="huifupay") String ifCode,@RequestParam(required=false) Long id) {return ApiRes.ok(service.schema(ifCode,id,actor()));}
    @GetMapping("/definitions")
    @PreAuthorize("hasAnyAuthority('ENT_MCH_APPLYMENT_LIST','ENT_MCH_APPLYMENT_ADD')")
    public ApiRes definitions() {return ApiRes.ok(service.definitions());}
    @GetMapping("/availableChannels")
    @PreAuthorize("hasAnyAuthority('ENT_MCH_APPLYMENT_LIST','ENT_MCH_APPLYMENT_ADD')")
    public ApiRes channels(@RequestParam String appId) {return ApiRes.ok(service.channels(appId,actor()));}
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('ENT_MCH_APPLYMENT_VIEW') or @applymentReviewAccess.allowed()")
    public ApiRes detail(@PathVariable long id) {return ApiRes.ok(service.detail(id,actor()));}
    @GetMapping("/{id}/form")
    @PreAuthorize("hasAuthority('ENT_MCH_APPLYMENT_EDIT') or @applymentReviewAccess.allowed()")
    public ApiRes form(@PathVariable long id) {return ApiRes.ok(service.form(id,actor()));}
    @GetMapping("/{id}/channelMessages")
    @PreAuthorize("hasAuthority('ENT_MCH_APPLYMENT_EDIT')")
    public ApiRes messages(@PathVariable long id) {return ApiRes.ok(service.channelMessages(id,actor()));}
    @PostMapping
    @PreAuthorize("hasAuthority('ENT_MCH_APPLYMENT_ADD')")
    public ApiRes create(@RequestBody JSONObject data) {return ApiRes.ok(service.save(null,data,actor()));}
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('ENT_MCH_APPLYMENT_EDIT')")
    public ApiRes update(@PathVariable long id,@RequestBody JSONObject data) {return ApiRes.ok(service.save(id,data,actor()));}
    @GetMapping("/{id}/reusePreview")
    @PreAuthorize("hasAuthority('ENT_MCH_APPLYMENT_ADD') and hasAuthority('ENT_MCH_APPLYMENT_SYNC')")
    public ResponseEntity<ApiRes> reusePreview(@PathVariable long id,@RequestParam String appId) {return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiRes.ok(configs.reusePreview(id,appId,actor())));}
    @PostMapping("/{id}/reuse")
    @PreAuthorize("hasAuthority('ENT_MCH_APPLYMENT_ADD') and hasAuthority('ENT_MCH_APPLYMENT_SYNC')")
    public ApiRes reuse(@PathVariable long id,@RequestBody JSONObject data) {return ApiRes.ok(configs.reuse(id,data.getString("appId"),data,actor()));}
    @GetMapping("/{id}/configPreview")
    @PreAuthorize("hasAuthority('ENT_MCH_APPLYMENT_SYNC')")
    public ApiRes preview(@PathVariable long id) {return ApiRes.ok(configs.preview(id,actor()));}
    @PostMapping("/{id}/syncConfig")
    @PreAuthorize("hasAuthority('ENT_MCH_APPLYMENT_SYNC')")
    public ApiRes sync(@PathVariable long id,@RequestBody JSONObject data) {return ApiRes.ok(configs.sync(id,data,actor()));}
    @PostMapping("/{id}/materials")
    @PreAuthorize("hasAuthority('ENT_MCH_APPLYMENT_EDIT')")
    public ApiRes upload(@PathVariable long id,@RequestParam String fileType,@RequestParam MultipartFile file) throws Exception {
        if(file.getSize()>2*1024*1024)throw new com.jeequan.jeepay.core.exception.BizException("图片不能超过 2MB");
        byte[] bytes=file.getBytes();
        return ApiRes.ok(service.material(id,fileType,bytes,ApplymentImages.mediaType(bytes),actor()));
    }
    @GetMapping("/{id}/materials/{materialId}/preview")
    @PreAuthorize("hasAuthority('ENT_MCH_APPLYMENT_MATERIAL') or @applymentReviewAccess.allowed()")
    public ResponseEntity<byte[]> material(@PathVariable long id,@PathVariable long materialId) {
        JSONObject row=service.readMaterial(id,materialId,actor());
        byte[] bytes=Base64.getDecoder().decode(service.crypto().decrypt(row.getString("payloadCipher"),"material:"+materialId));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff").contentType(MediaType.parseMediaType(row.getString("mediaType"))).body(bytes);
    }
    @PostMapping("/{id}/review")
    @PreAuthorize("@applymentReviewAccess.allowed()")
    public ApiRes review(@PathVariable long id,@RequestBody JSONObject data) {return ApiRes.ok(service.review(id,data,actor()));}
    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAuthority('ENT_MCH_APPLYMENT_SUBMIT') and (!@mchApplymentService.autoOpenRequested(#id) or hasAuthority('ENT_MCH_APPLYMENT_OPEN'))")
    public ApiRes submit(@PathVariable long id,@RequestBody JSONObject data) {return ApiRes.ok(service.command(id,"SUBMIT",data,actor()));}
    @PostMapping("/{id}/query")
    @PreAuthorize("hasAuthority('ENT_MCH_APPLYMENT_QUERY')")
    public ApiRes query(@PathVariable long id,@RequestBody JSONObject data) {return ApiRes.ok(service.command(id,"QUERY",data,actor()));}
    @PostMapping("/{id}/close")
    @PreAuthorize("hasAuthority('ENT_MCH_APPLYMENT_CLOSE')")
    public ApiRes close(@PathVariable long id,@RequestBody JSONObject data) {return ApiRes.ok(service.command(id,"CLOSE",data,actor()));}
    @PostMapping("/{id}/open")
    @PreAuthorize("hasAuthority('ENT_MCH_APPLYMENT_OPEN')")
    public ApiRes open(@PathVariable long id,@RequestBody JSONObject data) {return ApiRes.ok(service.command(id,"OPEN",data,actor()));}
    @PostMapping("/{id}/recover")
    @PreAuthorize("hasAuthority('ENT_MCH_APPLYMENT_RECOVER')")
    public ApiRes recover(@PathVariable long id,@RequestBody JSONObject data) {return ApiRes.ok(service.command(id,"RECOVER",data,actor()));}

    @PostMapping("/{id}/realNames/load")
    @PreAuthorize("hasAuthority('ENT_MCH_APPLYMENT_QUERY')")
    public ApiRes realNames(@PathVariable long id, jakarta.servlet.http.HttpServletResponse response) {response.setHeader("Cache-Control","no-store");return ApiRes.ok(realNames.load(id,actor()));}
    @GetMapping("/{id}/realNames/{realNameId}/form")
    @PreAuthorize("hasAuthority('ENT_MCH_APPLYMENT_EDIT')")
    public ApiRes realNameForm(@PathVariable long id,@PathVariable long realNameId,jakarta.servlet.http.HttpServletResponse response) {response.setHeader("Cache-Control","no-store");return ApiRes.ok(realNames.form(id,realNameId,actor()));}
    @PostMapping("/{id}/realNames/{realNameId}/apply")
    @PreAuthorize("hasAuthority('ENT_MCH_APPLYMENT_EDIT')")
    public ApiRes realNameApply(@PathVariable long id,@PathVariable long realNameId,@RequestBody JSONObject data,jakarta.servlet.http.HttpServletResponse response) {response.setHeader("Cache-Control","no-store");return ApiRes.ok(realNames.command(id,realNameId,true,data,actor()));}
    @PostMapping("/{id}/realNames/{realNameId}/query")
    @PreAuthorize("hasAuthority('ENT_MCH_APPLYMENT_QUERY')")
    public ApiRes realNameQuery(@PathVariable long id,@PathVariable long realNameId,@RequestBody JSONObject data,jakarta.servlet.http.HttpServletResponse response) {response.setHeader("Cache-Control","no-store");return ApiRes.ok(realNames.command(id,realNameId,false,data,actor()));}

}
