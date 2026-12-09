package com.jeequan.jeepay.service.impl.applyment;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.exception.BizException;
import com.jeequan.jeepay.core.model.applyment.ApplymentActor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** 仅写可信商户号，保留人工 AppID、终端、费率和启用状态。 */
@Service
public class ApplymentConfigService {
    private final MchApplymentService service;
    public ApplymentConfigService(MchApplymentService service) { this.service = service; }
    private JSONObject config(JSONObject row, boolean lock) {
        return service.repository().one("SELECT * FROM t_pay_interface_config WHERE info_type=3 AND info_id=? AND if_code='huifupay'" + (lock ? " FOR UPDATE" : ""), row.getString("appId"));
    }
    private void lockTarget(JSONObject row) {
        JSONObject app=service.repository().one("SELECT app_id,mch_no,state FROM t_mch_app WHERE app_id=? FOR UPDATE",row.getString("appId"));
        if(app==null||app.getIntValue("state")!=1||!Objects.equals(app.getString("mchNo"),row.getString("mchNo")))throw new BizException("目标应用归属或状态已变化，请重新核验");
        JSONObject merchant=service.repository().one("SELECT isv_no,type,state FROM t_mch_info WHERE mch_no=? FOR UPDATE",app.getString("mchNo"));
        if(merchant==null||merchant.getIntValue("type")!=2||merchant.getIntValue("state")!=1||!Objects.equals(merchant.getString("isvNo"),row.getString("isvNo")))throw new BizException("商户服务商归属或状态已变化，请重新核验");
        JSONObject isv=service.repository().one("SELECT state FROM t_isv_info WHERE isv_no=? FOR UPDATE",merchant.getString("isvNo"));
        if(isv==null||isv.getIntValue("state")!=1)throw new BizException("所属服务商已停用");
    }
    public JSONObject preview(long id, ApplymentActor actor) {
        JSONObject row = service.owned(id, actor, false), cfg = config(row, false);
        JSONObject current = cfg == null ? new JSONObject() : JSON.parseObject(cfg.getString("ifParams"));
        JSONObject result = new JSONObject(); result.put("field", "huifuId"); result.put("before", current.getString("huifuId")); result.put("after", row.getString("channelMchNo"));
        result.put("expectedDigest", ApplymentCrypto.digest(cfg == null ? "" : cfg.getString("ifParams")));
        result.put("conflict", current.getString("huifuId") != null && !Objects.equals(current.getString("huifuId"), row.getString("channelMchNo")));
        result.put("newConfigState", 0); return result;
    }
    @Transactional(rollbackFor = Exception.class)
    public JSONObject sync(long id, JSONObject command, ApplymentActor actor) {
        JSONObject initial=service.owned(id,actor,false);
        JSONObject account=service.sourceAccount(initial,actor,true);
        JSONObject row=service.owned(id,actor,true);service.currentIdentity(row);service.isvConfig(row);
        if(row.get("sourceApplymentId")!=null) {
            account=service.sourceAccount(row,actor,false);service.queryConfig(account);
            if(!Objects.equals(account.getString("channelMchNo"),row.getString("channelMchNo"))||!Objects.equals(account.getString("channelEnv"),row.getString("channelEnv")))throw new BizException("来源账户或环境已变化，请由运营核验，不能自动替换当前应用的账户");
            for(String field:List.of("basicState","busiState","signState","currentRevision"))row.put(field,account.get(field));
        }
        if (!"APPROVED".equals(row.getString("basicState")) || !"OPENED".equals(row.getString("busiState")) || !"SIGNED".equals(row.getString("signState")) || row.getString("channelMchNo") == null)
            throw new BizException("请先确认开户、支付业务开通和协议签署结果");
        // 与所有本功能同步串行；唯一索引兜底首次配置并发插入。
        lockTarget(row);
        JSONObject cfg = config(row, true);
        String previous = cfg == null ? "" : cfg.getString("ifParams");
        JSONObject merged = previous.isBlank() ? new JSONObject(true) : JSON.parseObject(previous);
        String old = merged.getString("huifuId"), target = row.getString("channelMchNo");
        if (old != null && !old.isBlank() && !old.equals(target)) {
            if (!actor.manager() || !ApplymentCrypto.digest(previous).equals(command.getString("expectedDigest")))
                throw new BizException("现有汇付商户号不同，请由运营核验并确认最新参数差异");
        }
        merged.put("huifuId", target);
        if(row.get("sourceApplymentId")==null)mergeWechatIds(row,merged);
        String json = merged.toJSONString();
        if (json.getBytes(StandardCharsets.UTF_8).length > 4096) throw new BizException("合并后支付参数过长，请核对配置");
        if (cfg == null) service.repository().jdbc().update("INSERT INTO t_pay_interface_config (info_type,info_id,if_code,if_params,state,created_uid,created_by,updated_uid,updated_by) VALUES (3,?,'huifupay',?,0,?,'进件同步',?,'进件同步')", row.getString("appId"), json, actor.userId(), actor.userId());
        else if (!previous.equals(json)) {
            // 与旧手工入口同时写入时使用原值条件，避免无声覆盖。
            int updated = service.repository().jdbc().update("UPDATE t_pay_interface_config SET if_params=?,updated_uid=?,updated_by='进件同步' WHERE id=? AND if_params=?", json, actor.userId(), cfg.getLongValue("id"), previous);
            if (updated != 1) throw new BizException("支付参数已被修改，请重新预览差异");
        }
        service.repository().jdbc().update("INSERT INTO t_mch_applyment_app_binding (applyment_id,mch_no,app_id,isv_no,if_code,channel_mch_no,config_digest,source_revision) VALUES (?,?,?,?,'huifupay',?,?,?) ON DUPLICATE KEY UPDATE applyment_id=VALUES(applyment_id),channel_mch_no=VALUES(channel_mch_no),config_digest=VALUES(config_digest),source_revision=VALUES(source_revision)", id, row.getString("mchNo"), row.getString("appId"), row.getString("isvNo"), target, ApplymentCrypto.digest(json), row.getIntValue("currentRevision"));
        service.repository().jdbc().update("UPDATE t_mch_applyment SET config_state='SUCCESS',cache_state='PENDING',version=version+1 WHERE id=?", id);
        service.repository().jdbc().update("INSERT INTO t_mch_applyment_outbox (applyment_id,event_key) VALUES (?,?) ON DUPLICATE KEY UPDATE state='PENDING',next_run_at=CURRENT_TIMESTAMP(3)", id, id + ":" + ApplymentCrypto.digest(json));
        // 不建零费率通道，不自动启用，不覆盖任何未知扩展字段。
        service.log(id, "SYNC", "同步可信汇付商户号，保留费率及启用状态", actor);
        return service.detail(id, actor);
    }
    private void mergeWechatIds(JSONObject row,JSONObject merged) {
        JSONObject payload=service.snapshot(row),config=payload.getJSONObject("wxMerchantConfig");
        if(config==null||com.jeequan.jeepay.core.model.applyment.HuifupayWechatConfig.plan(payload,false).isEmpty())return;
        if(!service.wechatConfigReady(row))throw new BizException("微信商户配置尚未核验成功");
        JSONObject before=payload.getJSONObject("wxConfigBefore");
        for(String[] pair:List.of(new String[]{"wxAppId","wx_woa_app_id"},new String[]{"wxLiteAppId","wx_applet_app_id"})) {
            boolean used=com.jeequan.jeepay.core.model.applyment.HuifupayWechatConfig.plan(payload,false).stream().anyMatch(plan->plan.containsKey(pair[1]));
            String desired=config.getString(pair[1]);if(!used||desired==null||desired.isBlank())continue;
            String current=merged.getString(pair[0]),expected=before==null?null:before.getString(pair[0]);
            if(!Objects.equals(current,desired)&&!Objects.equals(current,expected))throw new BizException("微信 AppID 已被其他操作修改，请在应用支付配置核验冲突");
            merged.put(pair[0],desired);
        }
    }
    @Transactional(rollbackFor=Exception.class)
    public void syncWechatAppIds(long id) {
        JSONObject initial=service.internal(id);if(initial==null)throw new BizException("进件记录不存在");
        JSONObject row=service.owned(id,new ApplymentActor("SYSTEM",0L,initial.getString("mchNo")),true);service.requireOriginal(row);
        service.currentIdentity(row);service.queryConfig(row);
        if(!"APPROVED".equals(row.getString("basicState"))||!"OPENED".equals(row.getString("busiState"))||!service.wechatConfigReady(row))throw new BizException("微信配置尚未就绪");
        lockTarget(row);JSONObject cfg=config(row,true);
        String previous=cfg==null?"":Objects.toString(cfg.getString("ifParams"),"");JSONObject merged=previous.isBlank()?new JSONObject(true):JSON.parseObject(previous);
        String huifu=merged.getString("huifuId");if(huifu!=null&&!huifu.isBlank()&&!huifu.equals(row.getString("channelMchNo")))throw new BizException("目标应用汇付商户号冲突");
        merged.put("huifuId",row.getString("channelMchNo"));mergeWechatIds(row,merged);
        String json=merged.toJSONString();if(json.getBytes(StandardCharsets.UTF_8).length>4096)throw new BizException("合并后支付参数过长");
        if(cfg==null)service.repository().jdbc().update("INSERT INTO t_pay_interface_config(info_type,info_id,if_code,if_params,state,created_uid,created_by,updated_uid,updated_by) VALUES(3,?,'huifupay',?,0,0,'微信配置同步',0,'微信配置同步')",row.getString("appId"),json);
        else if(!previous.equals(json)) {
            if(service.repository().jdbc().update("UPDATE t_pay_interface_config SET if_params=?,updated_by='微信配置同步' WHERE id=? AND if_params=?",json,cfg.getLongValue("id"),previous)!=1)throw new BizException("支付参数已被修改，请核验微信 AppID");
        }
        service.repository().jdbc().update("UPDATE t_mch_applyment SET cache_state='PENDING',version=version+1 WHERE id=?",id);
        service.repository().jdbc().update("INSERT INTO t_mch_applyment_outbox(applyment_id,event_key) VALUES(?,?) ON DUPLICATE KEY UPDATE state='PENDING',next_run_at=CURRENT_TIMESTAMP(3)",id,id+":"+ApplymentCrypto.digest(json));
        service.log(id,"WX_APP_SYNC","已同步查询核验后的公众号/小程序 AppID，保留费率、终端及启用状态",new ApplymentActor("SYSTEM",0L,row.getString("mchNo")));
    }
    private JSONObject reusableSource(long sourceId,String targetAppId,ApplymentActor actor,boolean lock) {
        JSONObject source=service.owned(sourceId,actor,lock);service.requireOriginal(source);
        if(!"huifupay".equals(source.getString("ifCode")))throw new BizException("该渠道尚未实现账户复用适配");
        JSONObject target=service.application(targetAppId,actor);
        if(Objects.equals(source.getString("appId"),targetAppId))throw new BizException("这是来源申请所属应用，请继续原记录");
        if(!Objects.equals(source.getString("mchNo"),target.getString("mchNo"))||!Objects.equals(source.getString("isvNo"),target.getString("isvNo")))throw new BizException("只能复用同商户、同服务商下的渠道账户");
        if(!MchApplymentService.accountReady(source))throw new BizException("来源开户、业务开通及协议尚未全部确认，请先查询来源进件");
        service.queryConfig(source);
        JSONObject definition=service.repository().one("SELECT state,is_support_applyment FROM t_pay_interface_define WHERE if_code=?",source.getString("ifCode"));
        if(definition==null||definition.getIntValue("state")!=1||definition.getIntValue("isSupportApplyment")!=1)throw new BizException("该渠道尚未开放应用关联");
        JSONObject context=JSON.parseObject(source.toJSONString());context.put("appId",targetAppId);service.isvConfig(context);return source;
    }
    public JSONObject reusePreview(long sourceId,String targetAppId,ApplymentActor actor) {
        JSONObject source=reusableSource(sourceId,targetAppId,actor,false),target=service.application(targetAppId,actor);
        if(service.repository().one("SELECT id FROM t_mch_applyment WHERE app_id=? AND if_code=? AND (active_slot=1 OR basic_state='APPROVED') LIMIT 1",targetAppId,source.getString("ifCode"))!=null)
            throw new BizException("当前应用已有渠道记录，请继续该应用的原记录");
        JSONObject row=JSON.parseObject(source.toJSONString());row.put("appId",targetAppId);
        JSONObject cfg=config(row,false),params=cfg==null?new JSONObject():JSON.parseObject(cfg.getString("ifParams"));
        JSONObject result=new JSONObject();result.put("sourceId",sourceId);result.put("sourceNo",source.getString("applymentNo"));result.put("sourceAppId",source.getString("appId"));result.put("targetAppId",targetAppId);result.put("mchNo",target.getString("mchNo"));result.put("sourceVersion",source.getLongValue("version"));result.put("before",params.getString("huifuId"));result.put("after",source.getString("channelMchNo"));result.put("expectedDigest",ApplymentCrypto.digest(cfg==null?"":cfg.getString("ifParams")));result.put("conflict",params.getString("huifuId")!=null&&!params.getString("huifuId").isBlank()&&!params.getString("huifuId").equals(source.getString("channelMchNo")));result.put("canOverride",actor.manager());return result;
    }
    @Transactional(rollbackFor=Exception.class)
    public JSONObject reuse(long sourceId,String targetAppId,JSONObject command,ApplymentActor actor) {
        JSONObject source=reusableSource(sourceId,targetAppId,actor,true);
        // Same source -> target app lock ordering as ordinary sync; unique indexes fence concurrent requests.
        JSONObject targetContext=JSON.parseObject(source.toJSONString());targetContext.put("appId",targetAppId);lockTarget(targetContext);
        JSONObject existing=service.repository().one("SELECT * FROM t_mch_applyment WHERE app_id=? AND if_code=? AND (active_slot=1 OR basic_state='APPROVED') ORDER BY id DESC LIMIT 1 FOR UPDATE",targetAppId,source.getString("ifCode"));
        if(existing!=null) {
            if(Objects.equals(existing.getLong("sourceApplymentId"),Long.valueOf(sourceId)))return service.detail(existing.getLongValue("id"),actor);
            throw new BizException("当前应用已有渠道记录，请继续该应用的原记录");
        }
        JSONObject preview=reusePreview(sourceId,targetAppId,actor);
        if(command.getLongValue("sourceVersion")!=source.getLongValue("version")||!Objects.equals(command.getString("expectedDigest"),preview.getString("expectedDigest")))throw new BizException("来源状态或目标参数已变化，请重新核对复用预览");
        if(preview.getBooleanValue("conflict")&&(!actor.manager()||!command.getBooleanValue("replaceConfirmed")))throw new BizException("目标应用已有不同渠道商户号，请由运营核验并明确确认，原参数已保留");
        long id=service.repository().insert("INSERT INTO t_mch_applyment (applyment_no,mch_no,app_id,isv_no,if_code,merchant_type,channel_env,source_applyment_id,channel_account_slot,basic_state,busi_state,sign_state,channel_mch_no,current_revision,created_uid,created_sys_type) VALUES (?,?,?,?,?,?,?,?,NULL,'APPROVED','OPENED','SIGNED',?,0,?,?)",MchApplymentService.number("AB"),source.getString("mchNo"),targetAppId,source.getString("isvNo"),source.getString("ifCode"),source.getString("merchantType"),source.getString("channelEnv"),sourceId,source.getString("channelMchNo"),actor.userId(),actor.sysType());
        service.log(id,"REUSE","创建应用账户复用记录，来源申请 "+source.getString("applymentNo"),actor);
        JSONObject result=sync(id,command,actor);
        service.log(sourceId,"APP_BINDING","已有渠道账户已关联目标应用 "+targetAppId+"，未重新开户",actor);
        return result;
    }

}
