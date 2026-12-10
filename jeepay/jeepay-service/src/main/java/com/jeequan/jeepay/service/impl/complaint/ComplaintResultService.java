package com.jeequan.jeepay.service.impl.complaint;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.model.complaint.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static com.jeequan.jeepay.core.model.complaint.HuifupayComplaintProtocol.*;

/** 渠道响应验签后进入此事务，租约 fencing 防止旧 worker 覆盖新状态。 */
@Service
public class ComplaintResultService {
    private final ComplaintService service;
    private final ComplaintRepository repo;
    public ComplaintResultService(ComplaintService service){this.service=service;this.repo=service.repository();}
    private ComplaintActor actor(JSONObject t){return new ComplaintActor(t.getString("actorSysType"),t.getLong("actorId"),"MCH".equals(t.getString("actorSysType"))?t.getString("mchNo"):null);}
    private boolean fence(JSONObject task,String owner){JSONObject t=repo.one("SELECT state,lease_owner FROM t_complaint_task WHERE id=? FOR UPDATE",task.getLongValue("id"));return t!=null&&"RUNNING".equals(t.getString("state"))&&Objects.equals(owner,t.getString("leaseOwner"));}
    @Transactional(rollbackFor=Exception.class)
    public void complete(JSONObject task,String owner,JSONObject response){
        if(!fence(task,owner))return;
        long taskId=task.getLongValue("id");String source=task.getString("sourceType"),action=task.getString("action");
        String code=response.getString("resp_code"),desc=response.getString("resp_desc");
        boolean success="00000000".equals(code)&&(!"HOTLINE_400".equals(source)||"S".equals(response.getString("trans_stat")));
        if(!success){fail(task,owner,code==null&&mutation(action)?"UNKNOWN":"FAILED",code==null?"INVALID_RESPONSE":code,desc==null?"渠道未返回成功结果":desc);return;}
        JSONObject input=service.plain(task.getString("requestCipher"),"complaint-task:"+taskId);
        Long id=task.getLong("complaintId");
        if("SYNC".equals(action)||"QUERY".equals(action)){
            JSONArray entries=list(response,source);
            int requestedPage=Math.max(1,input.getIntValue("page"));
            if(entries.isEmpty()&&response.getLongValue("total_count")>(requestedPage-1)*50L)
                throw new IllegalStateException("MISSING_CHANNEL_COMPLAINT_LIST");
            if(entries.size()>50)throw new IllegalStateException("INVALID_CHANNEL_PAGE");
            for(int i=0;i<entries.size();i++){
                if("QUERY".equals(action)){
                    JSONObject requested=service.owned(id,new ComplaintActor("MGR",null,null),false);
                    if(!Objects.equals(requested.getString("channelComplaintNo"),entries.getJSONObject(i).getString("HOTLINE_400".equals(source)?"ticket_id":"complaint_id")))throw new SecurityException("CHANNEL_COMPLAINT_MISMATCH");
                }
                ingest(task,entries.getJSONObject(i));
            }
            if("QUERY".equals(action)&&entries.isEmpty())throw new IllegalStateException("CHANNEL_COMPLAINT_NOT_FOUND");
            if("SYNC".equals(action)) {
                JSONObject summary=new JSONObject();summary.put("count",entries.size());summary.put("total",response.getString("total_count"));
                // 接续分页继承服务器生成的账户范围，每页独立记录。异常不会悄悄忽略后续页。
                int page=Math.max(1,input.getIntValue("page"));long total=response.getLongValue("total_count");
                if(entries.size()==50&&(total==0||page*50L<total)){
                    if(page>=100000)throw new IllegalStateException("PAGE_LIMIT_REACHED");
                    input.put("page",page+1);input.put("requestKey",ComplaintService.number());
                    JSONObject next=service.sync(input,actor(task));summary.put("nextTaskId",next.getLongValue("id"));
                }
                response=summary;
            }
        }else if("HISTORY".equals(action)){
            JSONArray history=array(response,"complaint_history_list");
            for(int i=0;i<history.size();i++){
                JSONObject h=history.getJSONObject(i);String log=h.getString("log_id");if(log==null||log.isBlank())continue;
                if(repo.one("SELECT id FROM t_complaint_record WHERE complaint_id=? AND external_key=?",id,log)==null)
                    service.record(id,"HISTORY","渠道协商记录",h,actor(task),log);
            }
        }else if("PICTURE".equals(action)){
            required(response,"media_data",12*1024*1024);
        }else if("UPLOAD".equals(action)){
            String file=required(response,"file_id",128);
            repo.jdbc().update("UPDATE t_complaint_attachment SET channel_file_id=?,state='SUCCESS' WHERE id=? AND complaint_id=?",file,input.getLongValue("attachmentId"),id);
        }else if(mutation(action)){
            service.record(id,action,"渠道已接受处理操作，最终状态请查询确认",input,actor(task),"task:"+taskId);
            repo.jdbc().update("UPDATE t_complaint SET pending_task_id=NULL,local_state='WAITING_CHANNEL',last_error_code=NULL,last_error_desc=NULL,version=version+1 WHERE id=? AND pending_task_id=?",id,taskId);
        }
        repo.jdbc().update("UPDATE t_complaint_task SET state='SUCCESS',result_cipher=?,lease_until=NULL,error_code=NULL,error_desc=NULL WHERE id=? AND lease_owner=?",service.crypto().encrypt(response.toJSONString(),"complaint-task-result:"+taskId),taskId,owner);
    }
    private void ingest(JSONObject task,JSONObject raw){
        String source=task.getString("sourceType");boolean hotline="HOTLINE_400".equals(source);
        String channelNo=required(raw,hotline?"ticket_id":"complaint_id",64);
        String merchant=raw.getString(hotline?"merchant_no":"huifu_id");
        if(merchant!=null&&!merchant.isBlank()&&!merchant.equals(task.getString("channelMchNo")))throw new SecurityException("CHANNEL_MERCHANT_MISMATCH");
        JSONObject old=repo.one("SELECT * FROM t_complaint WHERE if_code='huifupay' AND channel_env=? AND isv_no=? AND source_type=? AND channel_complaint_no=? FOR UPDATE",task.getString("channelEnv"),task.getString("isvNo"),source,channelNo);
        if(old!=null&&(!Objects.equals(old.getString("mchNo"),task.getString("mchNo"))||!Objects.equals(old.getString("channelMchNo"),task.getString("channelMchNo"))))throw new SecurityException("LOCAL_MERCHANT_MISMATCH");
        long id=old==null?repo.insert("INSERT INTO t_complaint(complaint_no,if_code,source_type,channel_env,isv_no,mch_no,channel_mch_no,channel_complaint_no) VALUES (?,'huifupay',?,?,?,?,?,?)","CP"+ComplaintService.number(),source,task.getString("channelEnv"),task.getString("isvNo"),task.getString("mchNo"),task.getString("channelMchNo"),channelNo):old.getLongValue("id");
        String original=raw.getString(hotline?"event":"complaint_state");
        repo.jdbc().update("UPDATE t_complaint SET platform_mch_id=?,sub_mch_id=?,channel_state=?,normalized_state=?,complaint_time=?,payload_cipher=?,synced_at=CURRENT_TIMESTAMP(3),version=version+1 WHERE id=?",raw.getString("mchid"),raw.getString("complainted_mchid"),original,state(source,original),raw.getString("complaint_time"),service.crypto().encrypt(raw.toJSONString(),"complaint:"+id),id);
        // 只以明确的本系统订单号/汇付流水匹配，同商户同服务商、同渠道再次约束；不猜默认应用。
        Set<String> orders=new LinkedHashSet<>();
        for(String key:List.of("out_trade_no","transaction_no","external_transaction_no")){
            String value=raw.getString(key);if(value==null||value.isBlank())continue;
            for(JSONObject p:repo.rows("SELECT pay_order_id FROM t_pay_order WHERE mch_no=? AND isv_no=? AND if_code='huifupay' AND (pay_order_id=? OR channel_order_no=?)",task.getString("mchNo"),task.getString("isvNo"),value,value))orders.add(p.getString("payOrderId"));
        }
        for(String order:orders)if(repo.one("SELECT id FROM t_complaint_order WHERE complaint_id=? AND pay_order_id=?",id,order)==null)repo.insert("INSERT INTO t_complaint_order(complaint_id,pay_order_id) VALUES (?,?)",id,order);
        var apps=repo.rows("SELECT DISTINCT p.app_id FROM t_pay_order p JOIN t_complaint_order o ON o.pay_order_id=p.pay_order_id WHERE o.complaint_id=?",id);
        repo.jdbc().update("UPDATE t_complaint SET app_id=? WHERE id=?",apps.size()==1?apps.get(0).getString("appId"):null,id);
        if(old==null||!Objects.equals(original,old.getString("channelState")))service.record(id,"SYNC","同步渠道客诉状态",new JSONObject(Map.of("channelState",Objects.toString(original,""))),new ComplaintActor("MGR",null,null),null);
    }
    @Transactional(rollbackFor=Exception.class)
    public void fail(JSONObject task,String owner,String state,String code,String desc){
        if(!fence(task,owner))return;
        code=clip(code,64);desc=clip(desc,512);
        repo.jdbc().update("UPDATE t_complaint_task SET state=?,error_code=?,error_desc=?,lease_until=NULL WHERE id=? AND lease_owner=?",state,code,desc,task.getLongValue("id"),owner);
        Long id=task.getLong("complaintId");
        if(id!=null){
            repo.jdbc().update("UPDATE t_complaint SET last_error_code=?,last_error_desc=?,pending_task_id=CASE WHEN ?='UNKNOWN' THEN pending_task_id ELSE NULL END WHERE id=? AND (pending_task_id=? OR pending_task_id IS NULL)",code,desc,state,id,task.getLongValue("id"));
            if("UPLOAD".equals(task.getString("action"))){JSONObject p=service.plain(task.getString("requestCipher"),"complaint-task:"+task.getLongValue("id"));repo.jdbc().update("UPDATE t_complaint_attachment SET state='FAILED' WHERE id=? AND complaint_id=?",p.getLongValue("attachmentId"),id);}
            JSONObject error=new JSONObject();error.put("code",code);error.put("description",desc);service.record(id,"OPERATION_ERROR","渠道操作未成功："+task.getString("action"),error,actor(task),null);
        }
    }
    private String clip(String s,int limit){return s==null?null:s.substring(0,Math.min(s.length(),limit));}
}
