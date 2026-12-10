package com.jeequan.jeepay.pay.complaint;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.model.complaint.*;
import com.jeequan.jeepay.core.model.params.huifupay.HuifupayIsvParams;
import com.jeequan.jeepay.pay.channel.huifupay.*;
import com.jeequan.jeepay.service.impl.complaint.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static com.jeequan.jeepay.core.model.complaint.HuifupayComplaintProtocol.*;

@Component @Slf4j
public class HuifupayComplaintWorker {
    private final ComplaintService service;
    private final ComplaintResultService results;
    private final HuifupayClient client;
    public HuifupayComplaintWorker(ComplaintService service,ComplaintResultService results,HuifupayClient client){this.service=service;this.results=results;this.client=client;}
    @Scheduled(fixedDelay=3000,initialDelay=15000)
    public void poll(){
        var repo=service.repository();
        try {
            for(JSONObject task:repo.rows("SELECT * FROM t_complaint_task WHERE state='RUNNING' AND lease_until<CURRENT_TIMESTAMP(3) LIMIT 20"))
                results.fail(task,task.getString("leaseOwner"),mutation(task.getString("action"))?"UNKNOWN":"FAILED","LEASE_EXPIRED","处理进程中断，请查询渠道结果后核验");
            for(JSONObject task:repo.rows("SELECT * FROM t_complaint_task WHERE state='QUEUED' ORDER BY id LIMIT 5")){
                String owner=ComplaintService.number();
                if(repo.jdbc().update("UPDATE t_complaint_task SET state='RUNNING',lease_owner=?,lease_until=DATE_ADD(CURRENT_TIMESTAMP(3),INTERVAL 180 SECOND) WHERE id=? AND state='QUEUED'",owner,task.getLongValue("id"))!=1)continue;
                execute(task,owner);
            }
        }catch(Exception e){log.warn("客诉任务调度异常 type={}",e.getClass().getSimpleName());}
    }
    public void execute(JSONObject task,String owner){
        boolean sent=false;
        String stage="LOAD_CONFIG";
        try {
            service.enabled();JSONObject cfg=service.config(task);
            var actor=new ComplaintActor("MGR",null,null);
            stage="LOAD_ACCOUNT";
            JSONObject account=service.account(task.getString("accountAppId"),actor);
            if(!Objects.equals(account.getString("channelMchNo"),task.getString("channelMchNo"))||!Objects.equals(account.getString("mchNo"),task.getString("mchNo"))||!Objects.equals(account.getString("channelEnv"),task.getString("channelEnv")))throw new SecurityException("ACCOUNT_CONTEXT_CHANGED");
            String action=task.getString("action"),source=task.getString("sourceType");long id=task.getLongValue("id");
            stage="PREPARE_REQUEST";
            JSONObject input=service.plain(task.getString("requestCipher"),"complaint-task:"+id);
            JSONObject row=task.get("complaintId")==null?account:service.owned(task.getLongValue("complaintId"),actor,false);
            if(mutation(action)&&(!Objects.equals(row.getLong("pendingTaskId"),id)||Set.of("COMPLETED","WITHDRAWN").contains(row.getString("normalizedState"))))throw new IllegalStateException("COMPLAINT_STATE_CHANGED");
            JSONObject data="UPLOAD".equals(action)?new JSONObject():request(source,action,row,input);
            data.put("req_seq_id",task.getString("reqSeqId"));data.put("req_date",LocalDate.now(ZoneId.of("Asia/Shanghai")).format(DateTimeFormatter.BASIC_ISO_DATE));
            JSONObject response;
            stage="CALL_CHANNEL";
            sent=true;
            if("UPLOAD".equals(action)){
                JSONObject a=service.attachment(row.getLongValue("id"),input.getLongValue("attachmentId"),actor);
                byte[] bytes=Base64.getDecoder().decode(service.plain(a.getString("payloadCipher"),"complaint-attachment:"+a.getLongValue("id")).getString("bytes"));
                data.put("file_type","F246");data.put("huifu_id",task.getString("channelMchNo"));
                response=client.picture(cfg.toJavaObject(HuifupayIsvParams.class),data,bytes,a.getString("mediaType"));
            }else response=client.post(cfg.toJavaObject(HuifupayIsvParams.class),path(source,action),data);
            stage="CHECK_RESPONSE";
            if(response==null)throw new IllegalStateException("EMPTY_CHANNEL_RESPONSE");
            if(response.containsKey("req_seq_id")&&!Objects.equals(response.getString("req_seq_id"),data.getString("req_seq_id")))throw new SecurityException("RESPONSE_REQUEST_MISMATCH");
            if(response.containsKey("req_date")&&!Objects.equals(response.getString("req_date"),data.getString("req_date")))throw new SecurityException("RESPONSE_DATE_MISMATCH");
            stage="SAVE_RESULT";
            results.complete(task,owner,response);
        }catch(Exception e){
            boolean unknown=sent&&mutation(task.getString("action"));
            String code;
            if(e instanceof HuifupayHttpException http)code="HF_HTTP_"+http.status();
            else if(e instanceof HuifupayResponseException response)code=response.taskErrorCode();
            else code="LOCAL_"+stage+"_ERROR";
            String description=unknown?"请求结果待核验，请查询渠道及协商记录，确认后再重试":switch(stage){
                case "SAVE_RESULT" -> "渠道已响应，但本地结果解析或保存失败，请核对服务日志";
                case "CHECK_RESPONSE" -> "渠道响应上下文校验失败，请核对请求流水及返回格式";
                case "CALL_CHANNEL" -> "渠道请求或响应校验失败，请核对接口返回码及服务日志";
                case "LOAD_CONFIG" -> "加载客诉开关或服务商配置失败，请核对配置状态";
                case "LOAD_ACCOUNT" -> "校验应用渠道账户失败，请核对应用及商户归属";
                default -> "准备客诉请求失败，请核对资料及服务日志";
            };
            results.fail(task,owner,unknown?"UNKNOWN":"FAILED",code,description+"（阶段："+stage+"）");
            // 仅输出项目代码位置，不把异常自由文本、请求、响应正文或密钥带入日志。
            String frames=Arrays.stream(e.getStackTrace()).filter(frame->frame.getClassName().startsWith("com.jeequan.jeepay."))
                    .limit(5).map(StackTraceElement::toString).collect(java.util.stream.Collectors.joining(" <- "));
            log.warn("Huifu complaint operation failed taskId={} action={} stage={} failureClass={} frames={}",task.getLongValue("id"),task.getString("action"),stage,e.getClass().getSimpleName(),frames);
        }
    }
}
