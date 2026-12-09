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
        JSONObject row = service.owned(id, actor, true); service.currentIdentity(row); service.isvConfig(row);
        if (!"APPROVED".equals(row.getString("basicState")) || !"OPENED".equals(row.getString("busiState")) || !"SIGNED".equals(row.getString("signState")) || row.getString("channelMchNo") == null)
            throw new BizException("请先确认开户、支付业务开通和协议签署结果");
        // 与所有本功能同步串行；唯一索引兜底首次配置并发插入。
        service.repository().one("SELECT app_id FROM t_mch_app WHERE app_id=? FOR UPDATE", row.getString("appId"));
        JSONObject cfg = config(row, true);
        String previous = cfg == null ? "" : cfg.getString("ifParams");
        JSONObject merged = previous.isBlank() ? new JSONObject(true) : JSON.parseObject(previous);
        String old = merged.getString("huifuId"), target = row.getString("channelMchNo");
        if (old != null && !old.isBlank() && !old.equals(target)) {
            if (!actor.manager() || !ApplymentCrypto.digest(previous).equals(command.getString("expectedDigest")))
                throw new BizException("现有汇付商户号不同，请由运营核验并确认最新参数差异");
        }
        merged.put("huifuId", target);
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
}
