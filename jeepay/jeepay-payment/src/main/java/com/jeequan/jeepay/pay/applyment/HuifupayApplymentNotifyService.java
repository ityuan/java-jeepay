package com.jeequan.jeepay.pay.applyment;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.model.applyment.ApplymentActor;
import com.jeequan.jeepay.pay.channel.huifupay.HuifupaySignUtils;
import com.jeequan.jeepay.service.impl.applyment.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class HuifupayApplymentNotifyService {
    private final MchApplymentService service;
    public HuifupayApplymentNotifyService(MchApplymentService service) { this.service=service; }
    @Transactional(rollbackFor=Exception.class)
    public String receive(String raw,String sign) {
        if(raw==null||sign==null||raw.length()>65536||sign.length()>1024)throw new SecurityException("通知格式无效");
        JSONObject data=JSON.parseObject(raw); String seq=data.getString("req_seq_id");
        if(seq==null||!seq.matches("[a-zA-Z0-9]{1,32}"))throw new SecurityException("通知流水无效");
        JSONObject task=service.repository().one("SELECT * FROM t_mch_applyment_task WHERE req_seq_id=? AND task_type IN ('SUBMIT','OPEN','WX_CONFIG')",seq);
        if(task==null)throw new SecurityException("未知申请");
        JSONObject row=service.repository().one("SELECT * FROM t_mch_applyment WHERE id=? FOR UPDATE",task.getLongValue("applymentId"));
        JSONObject stored=service.repository().one("SELECT if_params FROM t_pay_interface_config WHERE info_type=1 AND info_id=? AND if_code='huifupay'",row.getString("isvNo"));
        if(stored==null)throw new SecurityException("服务商配置不存在");
        JSONObject config=JSON.parseObject(stored.getString("ifParams"));
        if(!MchApplymentService.environment(config).equals(row.getString("channelEnv"))||!HuifupaySignUtils.verifyNotification(raw,sign,config.getString("huifuPublicKey")))throw new SecurityException("通知验签失败");
        if(!task.getString("reqDate").equals(data.getString("req_date"))||(data.getString("product_id")!=null&&!config.getString("productId").equals(data.getString("product_id"))))throw new SecurityException("通知日期或产品号不匹配");
        if(row.getString("channelMchNo")!=null&&data.getString("huifu_id")!=null&&!row.getString("channelMchNo").equals(data.getString("huifu_id")))throw new SecurityException("通知商户不匹配");
        // 旧轮已持久化且验签通过，可幂等应答，但不得更新当前轮。
        if(row.getIntValue("currentRevision")==task.getIntValue("revisionNo")) {
            if("WX_CONFIG".equals(task.getString("taskType"))) {
                service.enqueueWechatQuery(row,task.getLongValue("id"));
                return "RECV_ORD_ID_"+seq;
            }
            String mch=data.getString("huifu_id"),apply=data.getString("apply_no");
            if(mch!=null&&!mch.isBlank()) {
                String col="OPEN".equals(task.getString("taskType"))?"busi_apply_no":"basic_apply_no";
                String old=row.getString("OPEN".equals(task.getString("taskType"))?"busiApplyNo":"basicApplyNo");
                if(old!=null&&apply!=null&&!old.equals(apply))throw new SecurityException("通知申请号不匹配");
                service.repository().jdbc().update("UPDATE t_mch_applyment SET channel_mch_no=COALESCE(channel_mch_no,?),"+col+"=COALESCE("+col+",?) WHERE id=?",mch,apply,row.getLongValue("id"));
            }
            JSONObject latest=service.internal(row.getLongValue("id"));
            if(latest.getString("channelMchNo")!=null)
                service.enqueue(latest,"QUERY","notify:"+ApplymentCrypto.digest(seq+":"+raw),new JSONObject());
            service.log(row.getLongValue("id"),"NOTIFY","已验签接收渠道通知，等待查询核对",new ApplymentActor("CHANNEL",0L,row.getString("mchNo")));
        }
        return "RECV_ORD_ID_"+seq;
    }
}
