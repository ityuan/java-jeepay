package com.jeequan.jeepay.service.impl.complaint;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.exception.BizException;
import com.jeequan.jeepay.core.model.complaint.*;
import com.jeequan.jeepay.service.impl.applyment.ApplymentCrypto;
import com.jeequan.jeepay.core.model.applyment.ApplymentImages;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
import static com.jeequan.jeepay.core.model.complaint.HuifupayComplaintProtocol.*;

/** 双端共用客诉业务；HTTP 由支付进程执行，操作失败与本地办理状态分别保存。 */
@Service
public class ComplaintService {
    private final ComplaintRepository repo;
    private final ApplymentCrypto crypto;
    public ComplaintService(ComplaintRepository repo,ApplymentCrypto crypto){this.repo=repo;this.crypto=crypto;}
    public ComplaintRepository repository(){return repo;}
    public ApplymentCrypto crypto(){return crypto;}
    public static String number(){return UUID.randomUUID().toString().replace("-","");}
    public static String environment(JSONObject cfg){return ApplymentCrypto.digest(cfg.getString("sysId")+":"+cfg.getString("productId")+":"+Objects.toString(cfg.getString("gatewayUrl"),"https://api.huifu.com"));}
    public void enabled(){
        JSONObject d=repo.one("SELECT state,is_support_complaint FROM t_pay_interface_define WHERE if_code='huifupay'");
        if(d==null||d.getIntValue("state")!=1||d.getIntValue("isSupportComplaint")!=1)throw new BizException("汇付斗拱客诉接入未开启，请在支付接口配置中开启");
    }
    public JSONObject account(String appId,ComplaintActor actor){
        JSONObject a=repo.one("SELECT a.app_id,a.mch_no,m.isv_no,a.state AS app_state,m.state AS mch_state FROM t_mch_app a JOIN t_mch_info m ON a.mch_no=m.mch_no WHERE a.app_id=?",appId);
        if(a==null||(!actor.manager()&&!Objects.equals(actor.mchNo(),a.getString("mchNo"))))throw new BizException("应用不存在或无权访问");
        JSONObject c=repo.one("SELECT if_params FROM t_pay_interface_config WHERE info_type=3 AND info_id=? AND if_code='huifupay'",appId);
        if(c==null)throw new BizException("应用尚未配置汇付斗拱商户参数");
        a.put("channelMchNo",required(JSON.parseObject(c.getString("ifParams")),"huifuId",64));
        JSONObject cfg=config(a);a.put("channelEnv",environment(cfg));return a;
    }
    public JSONObject config(JSONObject row){
        JSONObject m=repo.one("SELECT isv_no FROM t_mch_info WHERE mch_no=?",row.getString("mchNo"));
        if(m==null||!Objects.equals(m.getString("isvNo"),row.getString("isvNo")))throw new BizException("商户服务商归属已变更，请先核验客诉归属");
        JSONObject c=repo.one("SELECT if_params,state FROM t_pay_interface_config WHERE info_type=1 AND info_id=? AND if_code='huifupay'",row.getString("isvNo"));
        if(c==null||c.getIntValue("state")!=1)throw new BizException("请先启用汇付斗拱服务商配置");
        JSONObject cfg=JSON.parseObject(c.getString("ifParams"));for(String key:List.of("sysId","productId","privateKey","huifuPublicKey"))required(cfg,key,10000);
        if(row.getString("channelEnv")!=null&&!environment(cfg).equals(row.getString("channelEnv")))throw new BizException("渠道环境已变更，请核对原客诉接入账户");
        return cfg;
    }
    public JSONObject owned(long id,ComplaintActor actor,boolean lock){
        JSONObject r=repo.one("SELECT * FROM t_complaint WHERE id=?"+(lock?" FOR UPDATE":""),id);
        if(r==null||(!actor.manager()&&!Objects.equals(actor.mchNo(),r.getString("mchNo"))))throw new BizException("客诉不存在或无权访问");return r;
    }
    public JSONObject list(ComplaintActor actor,JSONObject filter){
        List<Object> args=new ArrayList<>();List<String> where=new ArrayList<>();
        if(!actor.manager()){where.add("c.mch_no=?");args.add(actor.mchNo());}
        for(String key:List.of("sourceType","mchNo","appId","localState","normalizedState")){
            String value=filter.getString(key);if(value!=null&&!value.isBlank()){where.add("c."+key.replaceAll("([a-z])([A-Z])","$1_$2").toLowerCase()+"=?");args.add(value);}
        }
        String no=filter.getString("complaintNo");if(no!=null&&!no.isBlank()){where.add("(c.channel_complaint_no=? OR c.complaint_no=?)");args.add(no);args.add(no);}
        String from=" FROM t_complaint c LEFT JOIN t_mch_info m ON c.mch_no=m.mch_no"+(where.isEmpty()?"":" WHERE "+String.join(" AND ",where));
        long count=repo.jdbc().queryForObject("SELECT COUNT(*)"+from,Long.class,args.toArray());
        int page=Math.max(1,Math.min(filter.getIntValue("pageNumber"),100000));args.add((page-1)*20);
        var rows=repo.rows("SELECT c.id,c.complaint_no,c.source_type,c.mch_no,c.app_id,c.isv_no,c.channel_complaint_no,c.channel_state,c.normalized_state,c.local_state,c.assigned_uid,c.complaint_time,c.synced_at,c.last_error_code,c.last_error_desc,m.mch_name"+from+" ORDER BY c.id DESC LIMIT 20 OFFSET ?",args.toArray());
        JSONObject out=new JSONObject();out.put("records",rows);out.put("total",count);return out;
    }
    public JSONObject detail(long id,ComplaintActor actor){
        JSONObject r=owned(id,actor,false);r.put("payload",plain(r.getString("payloadCipher"),"complaint:"+id));r.remove("payloadCipher");
        var logs=repo.rows("SELECT * FROM t_complaint_record WHERE complaint_id=? ORDER BY id DESC LIMIT 200",id);
        for(JSONObject log:logs){log.put("payload",plain(log.getString("payloadCipher"),"complaint-record:"+log.getLongValue("id")));log.remove("payloadCipher");}
        r.put("records",logs);r.put("attachments",repo.rows("SELECT id,state,channel_file_id,created_at FROM t_complaint_attachment WHERE complaint_id=? ORDER BY id",id));
        r.put("orders",repo.rows("SELECT o.pay_order_id,p.app_id,p.mch_order_no,p.channel_order_no,p.amount,p.state FROM t_complaint_order o JOIN t_pay_order p ON o.pay_order_id=p.pay_order_id WHERE o.complaint_id=? AND p.mch_no=?",id,r.getString("mchNo")));
        r.put("tasks",repo.rows("SELECT id,action,state,error_code,error_desc,created_at,updated_at FROM t_complaint_task WHERE complaint_id=? ORDER BY id DESC LIMIT 30",id));
        r.put("channelEnabled",channelEnabled());return r;
    }
    private boolean channelEnabled(){try{enabled();return true;}catch(BizException e){return false;}}
    public JSONObject plain(String cipher,String context){return cipher==null?new JSONObject():JSON.parseObject(crypto.decrypt(cipher,context));}
    public JSONObject task(long id,ComplaintActor actor){
        JSONObject t=repo.one("SELECT * FROM t_complaint_task WHERE id=?",id);
        if(t==null||(!actor.manager()&&!Objects.equals(actor.mchNo(),t.getString("mchNo"))))throw new BizException("任务不存在或无权访问");
        if("SUCCESS".equals(t.getString("state"))&&Set.of("SYNC","PICTURE","HISTORY").contains(t.getString("action")))t.put("result",plain(t.getString("resultCipher"),"complaint-task-result:"+id));
        t.remove("requestCipher");t.remove("resultCipher");t.remove("requestHash");t.remove("leaseOwner");return t;
    }
    @Transactional(rollbackFor=Exception.class)
    public JSONObject sync(JSONObject input,ComplaintActor actor){
        enabled();JSONObject a=account(required(input,"appId",64),actor);String source=required(input,"sourceType",16);
        request(source,"SYNC",a,input);return queue(a,null,source,"SYNC",input,actor);
    }
    @Transactional(rollbackFor=Exception.class)
    public JSONObject command(long id,String action,JSONObject input,ComplaintActor actor){
        enabled();JSONObject row=owned(id,actor,true);String source=row.getString("sourceType");
        if("UPLOAD".equals(action)) {if(!"WECHAT".equals(source))throw new BizException("只有微信使用 F246 举证图片接口");}
        else {
            if("QUERY".equals(action)){input.put("beginDate",input.getString("beginDate")==null?LocalDate.now(ZoneId.of("Asia/Shanghai")).minusYears(1).toString():input.getString("beginDate"));input.put("endDate",input.getString("endDate")==null?LocalDate.now(ZoneId.of("Asia/Shanghai")).toString():input.getString("endDate"));}
            if("PICTURE".equals(action)&&!knownMedia(id,input.getString("mediaUrl"),row))throw new BizException("图片不属于当前投诉资料");
            JSONArray fileIds=new JSONArray();
            for(Object item:array(input,"attachmentIds")) {
                long file=Long.parseLong(item.toString());JSONObject att=repo.one("SELECT channel_file_id,state FROM t_complaint_attachment WHERE id=? AND complaint_id=?",file,id);
                if(att==null||!"SUCCESS".equals(att.getString("state")))throw new BizException("举证图片尚未上传成功");fileIds.add(att.getString("channelFileId"));
            }
            input.put("fileIds",fileIds);request(source,action,row,input);
        }
        config(row);return queue(row,id,source,action,input,actor);
    }
    private boolean knownMedia(long id,String url,JSONObject row){
        if(url==null)return false;
        if(containsUrl(plain(row.getString("payloadCipher"),"complaint:"+id),url))return true;
        for(JSONObject r:repo.rows("SELECT id,payload_cipher FROM t_complaint_record WHERE complaint_id=? AND record_type='HISTORY'",id))if(containsUrl(plain(r.getString("payloadCipher"),"complaint-record:"+r.getLongValue("id")),url))return true;return false;
    }
    private boolean containsUrl(Object value,String url){
        if(value instanceof JSONObject o)return o.values().stream().anyMatch(v->containsUrl(v,url));
        if(value instanceof JSONArray a)return a.stream().anyMatch(v->containsUrl(v,url));
        if(value instanceof String s){if(s.equals(url))return true;try{if(s.startsWith("["))return containsUrl(JSON.parseArray(s),url);if(s.startsWith("{"))return containsUrl(JSON.parseObject(s),url);}catch(Exception ignored){}}
        return false;
    }
    private JSONObject queue(JSONObject row,Long complaintId,String source,String action,JSONObject payload,ComplaintActor actor){
        String key=required(payload,"requestKey",64);if(!key.matches("[A-Za-z0-9_-]{16,64}"))throw new BizException("请求标识无效");
        JSONObject stable=new JSONObject(true);stable.putAll(payload);stable.remove("requestKey");
        String hash=ApplymentCrypto.digest(Objects.toString(complaintId,"")+":"+row.getString("appId")+":"+source+":"+action+":"+JSON.toJSONString(stable,com.alibaba.fastjson.serializer.SerializerFeature.MapSortField));
        JSONObject old=repo.one("SELECT * FROM t_complaint_task WHERE actor_sys_type=? AND actor_id=? AND request_key=?",actor.sysType(),actor.userId(),key);
        if(old!=null){if(!hash.equals(old.getString("requestHash")))throw new BizException("请求标识已用于其他操作");return task(old.getLongValue("id"),actor);}
        if(complaintId!=null&&mutation(action)) {
            if(row.get("pendingTaskId")!=null)throw new BizException("有待核验的处理请求，请先查询渠道结果，勿重复提交");
            if(Set.of("COMPLETED","WITHDRAWN").contains(row.getString("normalizedState")))throw new BizException("渠道客诉已结束，请先查询最新状态");
            JSONObject raw=plain(row.getString("payloadCipher"),"complaint:"+complaintId);
            if("HOTLINE_400".equals(source)){
                if("6".equals(raw.getString("event")))throw new BizException("该客诉已回复，请等待渠道新事件");
                if(repo.one("SELECT id FROM t_complaint_task WHERE complaint_id=? AND action='REPLY' AND state='SUCCESS' AND updated_at>=? LIMIT 1",complaintId,row.get("syncedAt"))!=null)throw new BizException("回复已提交，请先查询渠道最新事件");
            }
        }
        String app=row.getString("appId");if(app==null)app=accountApp(row);
        long id=repo.insert("INSERT INTO t_complaint_task(complaint_id,account_app_id,mch_no,isv_no,channel_mch_no,channel_env,source_type,action,request_key,request_hash,req_seq_id,actor_sys_type,actor_id) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",complaintId,app,row.getString("mchNo"),row.getString("isvNo"),row.getString("channelMchNo"),row.getString("channelEnv"),source,action,key,hash,number(),actor.sysType(),actor.userId());
        repo.jdbc().update("UPDATE t_complaint_task SET request_cipher=? WHERE id=?",crypto.encrypt(payload.toJSONString(),"complaint-task:"+id),id);
        if(complaintId!=null&&mutation(action))repo.jdbc().update("UPDATE t_complaint SET pending_task_id=?,last_error_code=NULL,last_error_desc=NULL WHERE id=?",id,complaintId);
        return task(id,actor);
    }
    private String accountApp(JSONObject row){
        for(JSONObject a:repo.rows("SELECT a.app_id,c.if_params FROM t_mch_app a JOIN t_pay_interface_config c ON c.info_id=a.app_id AND c.info_type=3 AND c.if_code='huifupay' WHERE a.mch_no=?",row.getString("mchNo")))
            if(Objects.equals(JSON.parseObject(a.getString("ifParams")).getString("huifuId"),row.getString("channelMchNo")))return a.getString("appId");
        throw new BizException("没有匹配的应用渠道账户，请先核对支付参数");
    }
    @Transactional(rollbackFor=Exception.class)
    public JSONObject upload(long id,byte[] bytes,JSONObject input,ComplaintActor actor){
        enabled();if(!"WECHAT".equals(owned(id,actor,true).getString("sourceType")))throw new BizException("此来源不使用微信举证图片接口");if(bytes.length>2*1024*1024)throw new BizException("图片不能超过 2MB");String media=ApplymentImages.mediaType(bytes);
        String digest=ApplymentCrypto.digest(Base64.getEncoder().encodeToString(bytes));
        JSONObject previous=repo.one("SELECT * FROM t_complaint_task WHERE actor_sys_type=? AND actor_id=? AND request_key=?",actor.sysType(),actor.userId(),required(input,"requestKey",64));
        if(previous!=null){JSONObject old=plain(previous.getString("requestCipher"),"complaint-task:"+previous.getLongValue("id"));if(previous.getLongValue("complaintId")!=id||!"UPLOAD".equals(previous.getString("action"))||!digest.equals(old.getString("fileHash")))throw new BizException("请求标识已用于其他上传");return task(previous.getLongValue("id"),actor);}
        input.put("fileHash",digest);
        long file=repo.insert("INSERT INTO t_complaint_attachment(complaint_id,media_type,payload_cipher) VALUES (?,?,'')",id,media);
        JSONObject p=new JSONObject();p.put("bytes",Base64.getEncoder().encodeToString(bytes));
        repo.jdbc().update("UPDATE t_complaint_attachment SET payload_cipher=? WHERE id=?",crypto.encrypt(p.toJSONString(),"complaint-attachment:"+file),file);
        input.put("attachmentId",file);return command(id,"UPLOAD",input,actor);
    }
    public JSONObject attachment(long id,long file,ComplaintActor actor){owned(id,actor,false);JSONObject a=repo.one("SELECT * FROM t_complaint_attachment WHERE id=? AND complaint_id=?",file,id);if(a==null)throw new BizException("图片不存在");return a;}
    @Transactional(rollbackFor=Exception.class)
    public JSONObject local(long id,JSONObject input,ComplaintActor actor,boolean assign){
        JSONObject row=owned(id,actor,true);
        if(assign){
            if(!actor.manager())throw new BizException("仅运营端可分派客诉");
            Long uid=input.getLong("assignedUid");if(uid!=null&&repo.one("SELECT sys_user_id FROM t_sys_user WHERE sys_user_id=? AND sys_type='MGR' AND state=1",uid)==null)throw new BizException("处理人不存在或已停用");
            repo.jdbc().update("UPDATE t_complaint SET assigned_uid=?,version=version+1 WHERE id=?",uid,id);record(id,"ASSIGN","分派处理人",input,actor,null);
        }else{
            String state=required(input,"localState",24);if(!Set.of("PENDING","PROCESSING","WAITING_CHANNEL","COMPLETED").contains(state))throw new BizException("办理状态无效");
            String note=text(input,"content",3000,true);repo.jdbc().update("UPDATE t_complaint SET local_state=?,version=version+1 WHERE id=?",state,id);JSONObject p=new JSONObject();p.put("content",note);record(id,"NOTE","更新本地办理记录",p,actor,null);
        }
        return detail(id,actor);
    }
    public long record(long id,String type,String summary,JSONObject payload,ComplaintActor actor,String externalKey){
        long r=repo.insert("INSERT INTO t_complaint_record(complaint_id,record_type,summary,operator_sys_type,operator_id,external_key) VALUES (?,?,?,?,?,?)",id,type,summary,actor.sysType(),actor.userId(),externalKey);
        repo.jdbc().update("UPDATE t_complaint_record SET payload_cipher=? WHERE id=?",crypto.encrypt(payload.toJSONString(),"complaint-record:"+r),r);return r;
    }
    public JSONObject options(ComplaintActor actor){
        JSONObject r=new JSONObject();r.put("enabled",channelEnabled());
        r.put("syncTasks",repo.rows("SELECT id,source_type,action,state,error_code,error_desc,created_at FROM t_complaint_task WHERE action='SYNC'"+(actor.manager()?"":" AND mch_no=?")+" ORDER BY id DESC LIMIT 30",actor.manager()?new Object[]{}:new Object[]{actor.mchNo()}));return r;
    }
    public List<JSONObject> assignees(ComplaintActor actor){if(!actor.manager())throw new BizException("仅运营端可分派客诉");return repo.rows("SELECT sys_user_id AS value,realname AS label FROM t_sys_user WHERE sys_type='MGR' AND state=1 ORDER BY sys_user_id LIMIT 500");}
    @Transactional(rollbackFor=Exception.class)
    public JSONObject resolveUnknown(long id,JSONObject input,ComplaintActor actor){
        JSONObject row=owned(id,actor,true);long taskId=row.getLongValue("pendingTaskId");
        JSONObject task=repo.one("SELECT * FROM t_complaint_task WHERE id=? AND complaint_id=? FOR UPDATE",taskId,id);
        if(task==null||!"UNKNOWN".equals(task.getString("state")))throw new BizException("没有需要核验的请求");
        if(!input.getBooleanValue("confirmed"))throw new BizException("请先核验渠道结果及协商记录");
        text(input,"content",3000,true);
        repo.jdbc().update("UPDATE t_complaint_task SET state='RESOLVED' WHERE id=?",taskId);
        repo.jdbc().update("UPDATE t_complaint SET pending_task_id=NULL,last_error_code=NULL,last_error_desc=NULL WHERE id=?",id);
        record(id,"RECONCILE","人工核验原渠道请求结果",input,actor,null);return detail(id,actor);
    }

}
