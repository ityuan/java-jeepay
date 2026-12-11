package com.jeequan.jeepay.pay.applyment;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.pay.channel.huifupay.HuifupayResponseException;
import lombok.extern.slf4j.Slf4j;
import com.jeequan.jeepay.components.mq.model.ResetIsvMchAppInfoConfigMQ;
import com.jeequan.jeepay.components.mq.vender.IMQSender;
import com.jeequan.jeepay.core.model.applyment.ApplymentActor;
import com.jeequan.jeepay.core.model.applyment.HuifupayApplymentSchema;
import com.jeequan.jeepay.core.model.params.huifupay.HuifupayIsvParams;
import com.jeequan.jeepay.service.impl.applyment.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.util.*;

/** 数据库队列为恢复依据；无需新增部署进程或将 service 反向依赖 payment。 */
@Component
@Slf4j
public class HuifupayApplymentWorker {
    private final MchApplymentService service;
    private final HuifupayApplymentAdapter adapter;
    private final ApplymentResultService results;
    private final ApplymentConfigService configs;
    private final IMQSender sender;
    private final ApplymentRealNameService realNames;
    public HuifupayApplymentWorker(MchApplymentService service, HuifupayApplymentAdapter adapter, ApplymentResultService results,
            ApplymentConfigService configs, IMQSender sender, ApplymentRealNameService realNames) {
        this.service=service; this.adapter=adapter; this.results=results; this.configs=configs; this.sender=sender; this.realNames=realNames;
    }
    @Scheduled(fixedDelayString="${jeepay.applyment.poll-ms:5000}", initialDelay=15000)
    public void poll() {
        // 外部提交租约过期后不重发开户/开通，先进入未知状态核验原请求。
        for (JSONObject task : service.repository().rows("SELECT * FROM t_mch_applyment_task WHERE state='RUNNING' AND lease_until<CURRENT_TIMESTAMP(3) LIMIT 20")) {
            String type=task.getString("taskType");
            if (Set.of("SUBMIT","OPEN","REALNAME_APPLY","WX_CONFIG").contains(type)) {
                int changed=service.repository().jdbc().update("UPDATE t_mch_applyment_task SET state='UNKNOWN',last_error_code='LEASE_EXPIRED' WHERE id=? AND state='RUNNING' AND lease_until<CURRENT_TIMESTAMP(3)",task.getLongValue("id"));
                if(changed==1) unknown(task,"LEASE_EXPIRED");
            } else service.repository().jdbc().update("UPDATE t_mch_applyment_task SET state='QUEUED',lease_owner=NULL WHERE id=? AND state='RUNNING' AND lease_until<CURRENT_TIMESTAMP(3)",task.getLongValue("id"));
        }
        for(JSONObject waiting:service.repository().rows("SELECT id FROM t_mch_applyment_task WHERE state='WAIT_MATERIAL' AND next_run_at<=CURRENT_TIMESTAMP(3) ORDER BY next_run_at,id LIMIT 100"))service.activateSubmission(waiting.getLongValue("id"));
        for (JSONObject task : service.repository().rows("SELECT * FROM t_mch_applyment_task WHERE state='QUEUED' AND next_run_at<=CURRENT_TIMESTAMP(3) ORDER BY id LIMIT 5")) {
            String owner=UUID.randomUUID().toString(); long id=task.getLongValue("id");
            if(service.repository().jdbc().update("UPDATE t_mch_applyment_task SET state='RUNNING',lease_owner=?,lease_until=DATE_ADD(CURRENT_TIMESTAMP(3),INTERVAL 180 SECOND),attempts=attempts+1 WHERE id=? AND state='QUEUED'",owner,id)!=1)continue;
            Attempt attempt = new Attempt();
            try {
                execute(task, attempt);
                service.repository().jdbc().update("UPDATE t_mch_applyment_task SET state='SUCCESS',lease_until=NULL WHERE id=? AND lease_owner=? AND state='RUNNING'",id,owner);
            } catch(Exception ex) {
                String type=task.getString("taskType");
                boolean unknown=Set.of("SUBMIT","OPEN","REALNAME_APPLY","WX_CONFIG").contains(type);
                String error=ApplymentFailureDiagnostics.code(ex);
                log.warn("Huifu applyment task failed taskId={} taskType={} stage={} failureClass={} code={}", id, type, attempt.stage, ex.getClass().getSimpleName(), error);
                if (ex instanceof HuifupayResponseException response) {
                    error = response.taskErrorCode();
                    log.warn("Huifu applyment response rejected taskId={} taskType={} diagnostic={}", id, type, response.safeSummary());
                }
                int attempts=task.getIntValue("attempts")+1;
                String state=unknown ? "UNKNOWN" : attempts>=8 ? "FAILED" : "QUEUED";
                service.repository().jdbc().update("UPDATE t_mch_applyment_task SET state=?,last_error_code=?,next_run_at=DATE_ADD(CURRENT_TIMESTAMP(3),INTERVAL ? SECOND),lease_until=NULL WHERE id=? AND lease_owner=? AND state='RUNNING'",state,error,Math.min(3600,30*(1<<Math.min(attempts,6))),id,owner);
                if(unknown) unknown(task,error);
                if("REALNAME_QUERY".equals(type)&&attempts>=8) realNames.failed(task,error);
                if("MATERIAL".equals(type)&&attempts>=8) {
                    JSONObject payload=payload(task);
                    service.repository().jdbc().update("UPDATE t_mch_applyment_material SET state='FAILED' WHERE id=?",payload.getLongValue("materialId"));
                }
            }
        }
        publishOutbox();
    }
    private JSONObject payload(JSONObject task) { return JSON.parseObject(service.crypto().decrypt(task.getString("requestCipher"),"task:"+task.getLongValue("id"))); }
    private void unknown(JSONObject task,String code) {
        if ("REALNAME_APPLY".equals(task.getString("taskType"))) { realNames.failed(task,code); return; }
        if("WX_CONFIG".equals(task.getString("taskType")))return;
        String column="OPEN".equals(task.getString("taskType"))?"busi_state":"basic_state";
        service.repository().jdbc().update("UPDATE t_mch_applyment SET "+column+"='UNKNOWN',last_error_code=?,version=version+1 WHERE id=? AND current_revision=? AND "+column+" IN ('QUEUED','REVIEWING')",code,task.getLongValue("applymentId"),task.getIntValue("revisionNo"));
    }
    private JSONObject request(JSONObject task) {
        JSONObject data=new JSONObject(true); data.put("req_seq_id",task.getString("reqSeqId")); data.put("req_date",task.getString("reqDate"));return data;
    }
    private static final class Attempt { String stage = "LOAD_CONTEXT"; }
    void execute(JSONObject task) throws Exception { execute(task, new Attempt()); }
    private void execute(JSONObject task, Attempt attempt) throws Exception {
        if("WAIT_MATERIAL".equals(task.getString("state"))) {
            if(!service.activateSubmission(task.getLongValue("id")))return;
            task=service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",task.getLongValue("id"));
        }
        JSONObject row=service.internal(task.getLongValue("applymentId"));
        if(row==null||(!Set.of("MATERIAL","REALNAME_APPLY","REALNAME_QUERY").contains(task.getString("taskType"))&&row.getIntValue("currentRevision")!=task.getIntValue("revisionNo")))return;
        service.requireOriginal(row);
        String type=task.getString("taskType");
        if(Set.of("SUBMIT","OPEN").contains(type)&&(!"APPROVED".equals(row.getString("reviewState"))||row.getIntValue("reviewRevision")!=task.getIntValue("revisionNo"))) {
            service.repository().jdbc().update("UPDATE t_mch_applyment_task SET state='CANCELED',last_error_code='PLATFORM_REVIEW_REQUIRED' WHERE id=?",task.getLongValue("id"));return;
        }
        if("MATERIAL".equals(type)&&!"APPROVED".equals(row.getString("basicState"))&&(!"APPROVED".equals(row.getString("reviewState"))||row.getIntValue("reviewRevision")!=row.getIntValue("currentRevision"))) {
            service.repository().jdbc().update("UPDATE t_mch_applyment_task SET state='CANCELED',last_error_code='PLATFORM_REVIEW_REQUIRED' WHERE id=?",task.getLongValue("id"));return;
        }
        if (Set.of("REALNAME_APPLY","REALNAME_QUERY").contains(type)) {
            JSONObject ctx=realNames.context(task), record=ctx.getJSONObject("record");
            boolean apply="REALNAME_APPLY".equals(type), wx="WX".equals(record.getString("channel"));
            String path=wx ? "/v2/merchant/busi/realname" : "/v2/merchant/busi/ali/realname";
            path += apply ? (wx ? "" : "/apply") : "/query";
            attempt.stage=apply ? "CALL_REALNAME_APPLY" : "CALL_REALNAME_QUERY";
            JSONObject response=adapter.post(ctx.getJSONObject("config").toJavaObject(HuifupayIsvParams.class),path,ctx.getJSONObject("data"));
            attempt.stage="SAVE_REALNAME_RESULT";
            realNames.complete(task,response);
            return;
        }
        HuifupayIsvParams cfg=(Set.of("QUERY","RECOVER","WX_CONFIG_QUERY").contains(type)?service.queryConfig(row):service.isvConfig(row)).toJavaObject(HuifupayIsvParams.class); JSONObject data=request(task);
        if("WX_CONFIG".equals(type)) {
            if(!service.wechatBusinessOpened(row))throw new IllegalStateException("微信配置必须等待当前版本的微信业务开通成功");
            data.putAll(payload(task));data.put("huifu_id",row.getString("channelMchNo"));data.put("async_return_url",service.notificationUrl());
            attempt.stage="CALL_WX_CONFIG";
            results.wechatSubmitted(task,adapter.post(cfg,"/v2/merchant/busi/config",data));return;
        }
        if("WX_CONFIG_QUERY".equals(type)) {
            JSONObject source=service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=? AND applyment_id=? AND revision_no=? AND task_type='WX_CONFIG'",payload(task).getLongValue("sourceTaskId"),row.getLongValue("id"),row.getIntValue("currentRevision"));
            if(source==null)throw new SecurityException("微信配置查询上下文不匹配");
            JSONObject expected=payload(source);data.put("huifu_id",row.getString("channelMchNo"));
            if(expected.containsKey("bank_channel_no"))data.put("bank_channel_no",expected.getString("bank_channel_no"));
            attempt.stage="QUERY_WX_CONFIG";
            if(results.wechatQueried(task,source,adapter.post(cfg,"/v2/merchant/busi/config/query",data))&&service.wechatConfigReady(service.internal(row.getLongValue("id")))) {
                try { configs.syncWechatAppIds(row.getLongValue("id")); }
                catch(Exception conflict) {service.repository().jdbc().update("UPDATE t_mch_applyment SET config_state='CONFLICT',last_error_code='WX_APP_SYNC_CONFLICT' WHERE id=?",row.getLongValue("id"));return;}
                syncConfiguration(service.internal(row.getLongValue("id")));
            }
            return;
        }
        if("MATERIAL".equals(type)) {
            long material=payload(task).getLongValue("materialId");
            JSONObject file=service.repository().one("SELECT * FROM t_mch_applyment_material WHERE id=? AND applyment_id=?",material,row.getLongValue("id"));
            if(file==null||"SUCCESS".equals(file.getString("state")))return;
            data.put("file_type",file.getString("fileType"));
            if(row.getString("channelMchNo")!=null)data.put("huifu_id",row.getString("channelMchNo"));
            byte[] bytes=Base64.getDecoder().decode(service.crypto().decrypt(file.getString("payloadCipher"),"material:"+material));
            attempt.stage="CALL_PICTURE";
            JSONObject response=adapter.picture(cfg,data,bytes,file.getString("mediaType"));
            if(!HuifupayApplymentAdapter.success(response)||response.getString("file_id")==null)throw new IllegalStateException("材料上传未确认");
            service.repository().jdbc().update("UPDATE t_mch_applyment_material SET state='SUCCESS',channel_file_id=? WHERE id=?",response.getString("file_id"),material);
            return;
        }
        if(Set.of("SUBMIT","OPEN").contains(type)) {
            attempt.stage="PREPARE_SUBMIT";
            data.putAll(payload(task));
            data.put("upper_huifu_id",cfg.getSysId());
            String callback=service.notificationUrl();
            data.put("async_return_url",callback);
            String path;
            if("OPEN".equals(type)) {
                data.put("union_conf_list", com.jeequan.jeepay.core.model.applyment.HuifupayMerchantBusiness.unionConfiguration(
                        (JSONObject) JSONObject.toJSON(cfg)));
                boolean modify=data.getBooleanValue("_modify");data.remove("_modify");
                data.put("huifu_id",row.getString("channelMchNo")); data.put("busi_async_return_url",callback);
                JSONObject agreement=JSON.parseObject(data.getString("agreement_info"));
                agreement.put("agreement_async_return_url",callback);data.put("agreement_info",agreement.toJSONString());path=modify?"/v2/merchant/busi/modify":HuifupayApplymentAdapter.OPEN;
            } else {
                data.put("ext_mer_id",row.getString("applymentNo"));
                path="ENT".equals(row.getString("merchantType"))?HuifupayApplymentAdapter.ENT:HuifupayApplymentAdapter.INDV;
                if(row.getString("channelMchNo")!=null) {
                    data.put("huifu_id",row.getString("channelMchNo"));
                    data=HuifupayApplymentSchema.modification(data);path="/v2/merchant/basicdata/modify";
                }
            }
            attempt.stage="CALL_SUBMIT";
            log.info("Huifu applyment submit taskId={} applymentId={} taskType={} path={} reqSeqId={}",
                    task.getLongValue("id"), row.getLongValue("id"), type, path, data.getString("req_seq_id"));
            JSONObject response = adapter.post(cfg,path,data);
            attempt.stage="SAVE_SUBMIT_RESULT";
            results.submitted(task,response);return;
        }
        if(Set.of("QUERY","RECOVER").contains(type)) {
            attempt.stage="CALL_QUERY";
            JSONObject candidate=payload(task);
            String mch="RECOVER".equals(type)?candidate.getString("huifuId"):row.getString("channelMchNo");
            String apply="RECOVER".equals(type)?candidate.getString("applyNo"):row.getString("basicApplyNo");
            data.put("huifu_id",mch);
            JSONObject basic=null,business=null,merchant=new JSONObject();
            if(apply==null||apply.isBlank()) {
                merchant=adapter.post(cfg,HuifupayApplymentAdapter.DETAIL,data);
            } else {
                data.put("apply_no",apply);
                basic=adapter.post(cfg,HuifupayApplymentAdapter.STATUS,data);
            }
            if("RECOVER".equals(type)) {
                JSONObject query=request(task);query.put("req_seq_id",task.getString("reqSeqId").substring(0,30)+"M1");query.put("huifu_id",mch);merchant=adapter.post(cfg,HuifupayApplymentAdapter.DETAIL,query);
            }
            if(row.getString("busiApplyNo")!=null) {
                JSONObject query=request(task);query.put("req_seq_id",task.getString("reqSeqId").substring(0,30)+"B1");query.put("huifu_id",mch);query.put("apply_no",row.getString("busiApplyNo"));
                business=adapter.post(cfg,HuifupayApplymentAdapter.STATUS,query);
            }
            attempt.stage="SAVE_QUERY_RESULT";
            results.queried(task,basic,business,merchant);
            JSONObject latest=service.internal(row.getLongValue("id"));
            syncConfiguration(latest);
        }
    }
    private void syncConfiguration(JSONObject row) {
        if("OPENED".equals(row.getString("busiState"))&&"SIGNED".equals(row.getString("signState"))&&service.wechatConfigReady(row)&&!"SUCCESS".equals(row.getString("configState"))) {
            try {configs.sync(row.getLongValue("id"),new JSONObject(),new ApplymentActor("SYSTEM",0L,row.getString("mchNo")));}
            catch(Exception failure) {JSONObject preview=configs.preview(row.getLongValue("id"),new ApplymentActor("SYSTEM",0L,row.getString("mchNo")));service.repository().jdbc().update("UPDATE t_mch_applyment SET config_state=? WHERE id=?",preview.getBooleanValue("conflict")||failure.getMessage()!=null&&failure.getMessage().contains("AppID")?"CONFLICT":"FAILED",row.getLongValue("id"));}
        }
    }
    @Scheduled(fixedDelay=60000,initialDelay=30000)
    public void reconcile() {
        for(JSONObject task:service.repository().rows("SELECT * FROM t_mch_applyment_task WHERE task_type='WX_CONFIG' AND state IN ('REVIEWING','UNKNOWN') ORDER BY id LIMIT 100")) {
            JSONObject row=service.internal(task.getLongValue("applymentId"));
            if(row!=null&&row.getIntValue("currentRevision")==task.getIntValue("revisionNo")) {
                try {service.enqueueWechatQuery(row,task.getLongValue("id"));}catch(org.springframework.dao.DuplicateKeyException ignored) { }
            }
        }
        for(JSONObject row:service.repository().rows("SELECT * FROM t_mch_applyment WHERE source_applyment_id IS NULL AND channel_mch_no IS NOT NULL AND basic_state<>'CLOSED' AND (basic_state IN ('REVIEWING','UNKNOWN') OR busi_state IN ('REVIEWING','UNKNOWN') OR (busi_state='OPENED' AND sign_state<>'SIGNED')) ORDER BY updated_at LIMIT 100")) {
            try {service.enqueue(row,"QUERY","query:"+row.getLongValue("id")+":"+System.currentTimeMillis()/30000,new JSONObject());}
            catch(org.springframework.dao.DuplicateKeyException ignored) { }
        }
    }
    private void publishOutbox() {
        for(JSONObject event:service.repository().rows("SELECT * FROM t_mch_applyment_outbox WHERE state='PENDING' AND next_run_at<=CURRENT_TIMESTAMP(3) ORDER BY id LIMIT 20")) {
            JSONObject row=service.internal(event.getLongValue("applymentId"));
            try {
                sender.send(ResetIsvMchAppInfoConfigMQ.build(ResetIsvMchAppInfoConfigMQ.RESET_TYPE_MCH_APP,null,row.getString("mchNo"),row.getString("appId")));
                service.repository().jdbc().update("UPDATE t_mch_applyment_outbox SET state='SENT' WHERE id=?",event.getLongValue("id"));
                service.repository().jdbc().update("UPDATE t_mch_applyment SET cache_state='SENT' WHERE id=?",row.getLongValue("id"));
            } catch(Exception ex) {service.repository().jdbc().update("UPDATE t_mch_applyment_outbox SET attempts=attempts+1,next_run_at=DATE_ADD(CURRENT_TIMESTAMP(3),INTERVAL 60 SECOND) WHERE id=?",event.getLongValue("id"));}
        }
    }
}
