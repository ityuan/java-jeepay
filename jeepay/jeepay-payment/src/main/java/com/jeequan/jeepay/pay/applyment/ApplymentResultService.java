package com.jeequan.jeepay.pay.applyment;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.model.applyment.ApplymentActor;
import com.jeequan.jeepay.core.model.applyment.HuifupayWechatConfig;
import com.jeequan.jeepay.service.impl.applyment.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

/** 所有可信查询结果在短事务内落库；通知只唤醒查询，不直接启用支付。 */
@Service
public class ApplymentResultService {
    private final MchApplymentService service;
    public ApplymentResultService(MchApplymentService service) { this.service = service; }
    @Transactional(rollbackFor = Exception.class)
    public void submitted(JSONObject task, JSONObject response) {
        long id = task.getLongValue("applymentId");
        JSONObject row = service.repository().one("SELECT * FROM t_mch_applyment WHERE id=? FOR UPDATE", id);
        if (row.getIntValue("currentRevision") != task.getIntValue("revisionNo")) return;
        JSONObject message = new JSONObject(); message.put("code", safeCode(response.getString("resp_code")));
        message.put("description", response.getString("resp_desc"));
        service.repository().jdbc().update("UPDATE t_mch_applyment_task SET result_cipher=? WHERE id=?", service.crypto().encrypt(message.toJSONString(), "taskResult:" + task.getLongValue("id")), task.getLongValue("id"));
        boolean open = "OPEN".equals(task.getString("taskType"));
        String huifu = response.getString("huifu_id"), apply = response.getString("apply_no");
        if (huifu != null && huifu.isBlank()) huifu = null;
        if (apply != null && apply.isBlank()) apply = null;
        if (row.getString("channelMchNo") != null && huifu != null && !row.getString("channelMchNo").equals(huifu)) throw new SecurityException("商户号不匹配");
        String code = response.getString("resp_code");
        boolean accepted = Set.of("00000000", "00000100", "90000000").contains(code == null ? "" : code);
        // 渠道实际返回的九位错误码：签约人三要素认证明确失败，不属于结果未知。
        boolean signerRejected = open && "000000120".equals(code);
        boolean uncertain = Set.of("00000102", "00000113", "00000002", "00000003", "00000004", "00000005").contains(code == null ? "" : code)
                || (!open && "99999999".equals(code)) || code == null || (!signerRejected && !code.matches("\\d{8}"));
        String state = accepted ? "REVIEWING" : uncertain ? "UNKNOWN" : "REJECTED";
        String current = row.getString(open ? "busiState" : "basicState");
        if (Set.of("APPROVED", "OPENED").contains(current)) state = current;
        if (accepted && (huifu == null || huifu.isBlank() || (open && (apply == null || apply.isBlank()))) && !Set.of("APPROVED", "OPENED").contains(current)) state = "UNKNOWN";
        String prefix = open ? "busi" : "basic";
        service.repository().jdbc().update("UPDATE t_mch_applyment SET " + prefix + "_state=?," + prefix + "_apply_no=COALESCE(?," + prefix + "_apply_no),channel_mch_no=COALESCE(?,channel_mch_no),last_error_code=?,version=version+1 WHERE id=?", state, apply, huifu, accepted ? null : safeCode(response.getString("resp_code")), id);
        if (open && !accepted) {
            service.repository().jdbc().update("UPDATE t_mch_applyment_task SET state=?,last_error_code=?,lease_until=NULL WHERE id=?",
                    "REJECTED".equals(state) ? "FAILED" : "UNKNOWN", safeCode(code), task.getLongValue("id"));
        }
        service.log(id, "CHANNEL_SUBMIT", open ? "业务开通受理结果已记录" : "商户开户受理结果已记录", new ApplymentActor("SYSTEM", 0L, row.getString("mchNo")));
    }
    @Transactional(rollbackFor = Exception.class)
    public void queried(JSONObject task, JSONObject basic, JSONObject business, JSONObject merchant) {
        long id = task.getLongValue("applymentId");
        JSONObject row = service.repository().one("SELECT * FROM t_mch_applyment WHERE id=? FOR UPDATE", id);
        if (row.getIntValue("currentRevision") != task.getIntValue("revisionNo")) return;
        if (basic != null && !HuifupayApplymentAdapter.success(basic)) throw new IllegalStateException("状态查询未受理成功");
        String channelMch = row.getString("channelMchNo");
        if ("RECOVER".equals(task.getString("taskType"))) {
            if (!HuifupayApplymentAdapter.success(merchant) || !row.getString("applymentNo").equals(merchant.getString("ext_mer_id"))) throw new SecurityException("核验账户与原申请不匹配");
            JSONObject request = JSON.parseObject(service.crypto().decrypt(task.getString("requestCipher"), "task:" + task.getLongValue("id")));
            channelMch = request.getString("huifuId");
            if (!channelMch.equals(basic.getString("huifu_id")) || !channelMch.equals(merchant.getString("huifu_id"))) throw new SecurityException("核验账户不匹配");
            service.repository().jdbc().update("UPDATE t_mch_applyment SET channel_mch_no=?,basic_apply_no=? WHERE id=?", channelMch, request.getString("applyNo"), id);
        }
        String basicState;
        if (basic == null) {
            if ("RECOVER".equals(task.getString("taskType")) || channelMch == null || channelMch.isBlank()
                    || (row.getString("basicApplyNo") != null && !row.getString("basicApplyNo").isBlank()))
                throw new SecurityException("商户详情查询上下文不匹配");
            JSONObject cfg = service.queryConfig(row);
            if (!HuifupayApplymentAdapter.success(merchant)
                    || !row.getString("applymentNo").equals(merchant.getString("ext_mer_id"))
                    || (merchant.getString("huifu_id") != null && !channelMch.equals(merchant.getString("huifu_id")))
                    || (merchant.getString("upper_huifu_id") != null && !cfg.getString("sysId").equals(merchant.getString("upper_huifu_id")))
                    || (merchant.getString("product_id") != null && !cfg.getString("productId").equals(merchant.getString("product_id"))))
                throw new SecurityException("商户详情与原进件归属不匹配");
            basicState = "NORMAL".equals(merchant.getString("mer_stat")) ? "APPROVED" : "UNKNOWN";
        } else {
            if (basic.getString("huifu_id") != null && !Objects.equals(channelMch, basic.getString("huifu_id"))) throw new SecurityException("开户查询商户号不匹配");
            basicState = HuifupayApplymentAdapter.auditState(basic.getString("apply_status"));
        }
        // 无确定状态的查询不得将已确认审核结果倒退为 UNKNOWN。
        if ("UNKNOWN".equals(basicState) || ("APPROVED".equals(row.getString("basicState")) && "REVIEWING".equals(basicState))) basicState = row.getString("basicState");
        String busiState = row.getString("busiState"), signState = row.getString("signState");
        JSONObject trusted = new JSONObject();
        if (row.getString("resultCipher") != null) trusted = JSON.parseObject(service.crypto().decrypt(row.getString("resultCipher"), "result:" + id));
        if (business != null) {
            if (!HuifupayApplymentAdapter.success(business) || (business.getString("huifu_id") != null && !Objects.equals(channelMch, business.getString("huifu_id")))) throw new SecurityException("业务开通查询不匹配");
            JSONObject status = HuifupayApplymentAdapter.status(business); trusted.putAll(status);
            trusted.put("businessRevision", task.getIntValue("revisionNo"));
            signState = status.getString("signState");
            String audit = status.getString("auditState");
            if ("REJECTED".equals(audit)) busiState = "REJECTED";
            else if ("APPROVED".equals(audit)) {
                JSONObject original = service.snapshot(row).getJSONObject("business");
                JSONObject products = status.getJSONObject("products");
                boolean ready = (!original.containsKey("wx_conf_list") || "OPENED".equals(products.getString("WX")))
                        && (!original.containsKey("ali_conf_list") || "OPENED".equals(products.getString("ALI")));
                busiState = ready ? "OPENED" : "REVIEWING";
            } else busiState = "REVIEWING";
        }
        String error = row.getString("lastErrorCode");
        if (business != null && !"REJECTED".equals(busiState)) error = null;
        else if (business == null && !Set.of("REJECTED", "UNKNOWN").contains(busiState)) error = null;
        service.repository().jdbc().update("UPDATE t_mch_applyment SET basic_state=?,busi_state=?,sign_state=?,result_cipher=?,last_error_code=?,version=version+1 WHERE id=?", basicState, busiState, signState, service.crypto().encrypt(trusted.toJSONString(), "result:" + id), error, id);
        service.autoOpenAfterApproval(service.internal(id));
        service.enqueueWechatConfigs(service.internal(id));
        service.log(id, "QUERY_RESULT", "已核对渠道审核、开通及签约状态", new ApplymentActor("SYSTEM", 0L, row.getString("mchNo")));
    }
    @Transactional(rollbackFor=Exception.class)
    public void wechatSubmitted(JSONObject task,JSONObject response) {
        long id=task.getLongValue("applymentId");JSONObject row=service.repository().one("SELECT * FROM t_mch_applyment WHERE id=? FOR UPDATE",id);
        if(row.getIntValue("currentRevision")!=task.getIntValue("revisionNo"))return;
        if(response.getString("huifu_id")!=null&&!Objects.equals(row.getString("channelMchNo"),response.getString("huifu_id")))throw new SecurityException("微信配置响应商户号不匹配");
        String code=response.getString("resp_code");
        boolean accepted=Set.of("00000000","00000100","90000000").contains(code==null?"":code);
        String state=accepted?"REVIEWING":Set.of("00000102","00000113","00000002","00000003","00000004","00000005","99999999").contains(code==null?"":code)||code==null||!code.matches("\\d{8}")?"UNKNOWN":"FAILED";
        JSONObject message=new JSONObject();message.put("code",safeCode(code));message.put("description",response.getString("resp_desc"));message.put("applyNo",response.getString("apply_no"));
        service.repository().jdbc().update("UPDATE t_mch_applyment_task SET state=?,result_cipher=?,last_error_code=?,lease_until=NULL WHERE id=?",state,service.crypto().encrypt(message.toJSONString(),"taskResult:"+task.getLongValue("id")),accepted?null:safeCode(code),task.getLongValue("id"));
        if(!"FAILED".equals(state))service.enqueueWechatQuery(row,task.getLongValue("id"));
        service.log(id,"WX_CONFIG_SUBMIT","微信商户配置响应已记录，等待查询核验",new ApplymentActor("SYSTEM",0L,row.getString("mchNo")));
    }
    @Transactional(rollbackFor=Exception.class)
    public boolean wechatQueried(JSONObject query,JSONObject source,JSONObject response) {
        long id=query.getLongValue("applymentId");JSONObject row=service.repository().one("SELECT * FROM t_mch_applyment WHERE id=? FOR UPDATE",id);
        if(row.getIntValue("currentRevision")!=query.getIntValue("revisionNo"))return false;
        if(!"00000000".equals(response.getString("resp_code")))throw new IllegalStateException("微信配置查询未成功");
        if(response.getString("huifu_id")!=null&&!Objects.equals(row.getString("channelMchNo"),response.getString("huifu_id")))throw new SecurityException("微信配置查询商户号不匹配");
        JSONObject expected=JSON.parseObject(service.crypto().decrypt(source.getString("requestCipher"),"task:"+source.getLongValue("id")));
        boolean verified=HuifupayWechatConfig.verified(expected,response);
        if(verified) {
            JSONObject result=new JSONObject();result.put("code","00000000");result.put("description","微信商户配置已通过查询核验");
            service.repository().jdbc().update("UPDATE t_mch_applyment_task SET state='SUCCESS',last_error_code=NULL,result_cipher=?,lease_until=NULL WHERE id=?",service.crypto().encrypt(result.toJSONString(),"taskResult:"+source.getLongValue("id")),source.getLongValue("id"));
            service.log(id,"WX_CONFIG_VERIFIED","微信商户配置已核验，等待同步目标应用 AppID",new ApplymentActor("SYSTEM",0L,row.getString("mchNo")));
        } else {
            JSONObject failure=HuifupayWechatConfig.failure(expected,response);
            if(failure!=null) {
                JSONObject result=new JSONObject();result.put("code","WX_CONFIG_REJECTED");String description=(Objects.toString(failure.getString("business_desc"),"")+" "+Objects.toString(failure.getString("bank_message"),"")).trim();if(description.isBlank())description="微信配置被拒绝，请核对汇付处理说明";result.put("description",description.substring(0,Math.min(2048,description.length())));
                service.repository().jdbc().update("UPDATE t_mch_applyment_task SET state='FAILED',last_error_code='WX_CONFIG_REJECTED',result_cipher=?,lease_until=NULL WHERE id=?",service.crypto().encrypt(result.toJSONString(),"taskResult:"+source.getLongValue("id")),source.getLongValue("id"));
                service.repository().jdbc().update("UPDATE t_mch_applyment SET last_error_code='WX_CONFIG_REJECTED' WHERE id=?",id);
            } else service.repository().jdbc().update("UPDATE t_mch_applyment_task SET state='QUEUED',next_run_at=TIMESTAMPADD(SECOND,60,CURRENT_TIMESTAMP(3)),last_error_code='WX_CONFIG_NOT_CONFIRMED',lease_until=NULL WHERE id=?",query.getLongValue("id"));
        }
        return verified;
    }
    public static String safeCode(String value) { return value != null && value.matches("[a-zA-Z0-9_-]{1,32}") ? value : "CHANNEL_REJECTED"; }
}
