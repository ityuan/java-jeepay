package com.jeequan.jeepay.service.impl.applyment;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.constants.CS;
import com.jeequan.jeepay.core.exception.BizException;
import com.jeequan.jeepay.core.model.applyment.*;
import com.jeequan.jeepay.service.mapper.applyment.ApplymentRepository;
import com.jeequan.jeepay.service.impl.SysConfigService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** 双端共用的进件编排。外部 HTTP 只由支付进程执行，数据库事务不等待上游。 */
@Service
public class MchApplymentService {
    private static final String PUBLIC_COLUMNS = "id,applyment_no,mch_no,app_id,isv_no,if_code,merchant_type,source_applyment_id,review_state,review_action,review_revision,review_reason,reviewed_uid,reviewed_at,basic_state,busi_state,sign_state,config_state,cache_state,channel_mch_no,basic_apply_no,busi_apply_no,current_revision,version,last_error_code,created_at,updated_at";
    private final ApplymentRepository repo;
    private final ApplymentCrypto crypto;
    private final SysConfigService systemConfig;
    public MchApplymentService(ApplymentRepository repo, ApplymentCrypto crypto, SysConfigService systemConfig) {
        this.repo = repo; this.crypto = crypto; this.systemConfig = systemConfig;
    }
    public ApplymentRepository repository() { return repo; }
    public ApplymentCrypto crypto() { return crypto; }
    public String notificationUrl() {
        try {
            String site = systemConfig.getDBApplicationConfig().getPaySiteUrl();
            var url = java.net.URI.create(site);
            if (!"https".equalsIgnoreCase(url.getScheme()) || url.getHost() == null || url.getUserInfo() != null || url.getRawQuery() != null || url.getRawFragment() != null) throw new IllegalArgumentException();
            String callback = site.replaceAll("/$", "") + "/api/applyments/notify/huifupay";
            if (callback.length() > 120) throw new IllegalArgumentException();
            return callback;
        } catch (Exception ex) { throw new BizException("请先配置渠道可访问的 HTTPS 支付网关，进件通知地址不能超过 120 字符"); }
    }
    public JSONObject owned(long id, ApplymentActor actor, boolean lock) {
        JSONObject row = repo.one("SELECT * FROM t_mch_applyment WHERE id=?" + (lock ? " FOR UPDATE" : ""), id);
        if (row == null || (!actor.manager() && !Objects.equals(actor.mchNo(), row.getString("mchNo"))))
            throw new BizException("进件记录不存在或无权访问");
        return row;
    }
    public JSONObject internal(long id) { return repo.one("SELECT * FROM t_mch_applyment WHERE id=?", id); }
    public JSONObject list(ApplymentActor actor,int page,String appId,String mchNo) {JSONObject filters=new JSONObject();filters.put("appId",appId);filters.put("mchNo",mchNo);return list(actor,page,filters);}
    public JSONObject list(ApplymentActor actor,int page,JSONObject filters) {
        List<Object> args=new ArrayList<>();List<String> conditions=new ArrayList<>();
        if(!actor.manager()){conditions.add("a.mch_no=?");args.add(actor.mchNo());}
        for(String key:List.of("appId","mchNo","isvNo","ifCode","reviewState","basicState","busiState","configState")) {
            String value=filters.getString(key);if(value!=null&&!value.isBlank()){String column=key.replaceAll("([a-z])([A-Z])","$1_$2").toLowerCase();conditions.add((Set.of("basicState","busiState").contains(key)?"COALESCE(source."+column+",a."+column+")":"a."+column)+"=?");args.add(value);}
        }
        for(String key:List.of("applymentNo","mchName")){String value=filters.getString(key);if(value!=null&&!value.isBlank()){conditions.add((key.equals("mchName")?"m.mch_name":"a.applyment_no")+" LIKE ?");args.add("%"+value.substring(0,Math.min(64,value.length()))+"%");}}
        for(String key:List.of("startDate","endDate")){String value=filters.getString(key);if(value!=null&&!value.isBlank()){LocalDate date;try{date=LocalDate.parse(value);}catch(Exception e){throw new BizException("请选择有效的申请日期");}conditions.add("a.created_at"+(key.equals("startDate")?">=?":"<?"));args.add(java.sql.Timestamp.valueOf((key.equals("endDate")?date.plusDays(1):date).atStartOfDay()));}}
        String from=" FROM t_mch_applyment a LEFT JOIN t_mch_info m ON m.mch_no=a.mch_no LEFT JOIN t_mch_app app ON app.app_id=a.app_id LEFT JOIN t_pay_interface_define d ON d.if_code=a.if_code LEFT JOIN t_mch_applyment source ON source.id=a.source_applyment_id";
        String where=conditions.isEmpty()?"":" WHERE "+String.join(" AND ",conditions);
        Long total=repo.jdbc().queryForObject("SELECT COUNT(*)"+from+where,Long.class,args.toArray());args.add(Math.min(Math.max(page-1,0),100000)*20);
        JSONObject result=new JSONObject();result.put("total",total);result.put("records",repo.rows("SELECT "+Arrays.stream(PUBLIC_COLUMNS.split(",")).map(c->Set.of("basic_state","busi_state","sign_state").contains(c)?"COALESCE(source."+c+",a."+c+") AS "+c:"a."+c).collect(java.util.stream.Collectors.joining(","))+",m.mch_name,app.app_name,d.if_name"+from+where+" ORDER BY a.id DESC LIMIT 20 OFFSET ?",args.toArray()));return result;
    }
    public JSONObject schema(String code,Long id,ApplymentActor actor) {
        if(id!=null){JSONObject row=owned(id,actor,false);requireOriginal(row);JSONObject rev=repo.one("SELECT schema_snapshot,schema_version FROM t_mch_applyment_revision WHERE applyment_id=? AND revision_no=?",id,row.getIntValue("currentRevision"));
            if(rev==null||rev.getString("schemaSnapshot")==null)throw new BizException("进件表单快照缺失，请核对数据完整性");
            JSONObject frozen=JSON.parseObject(rev.getString("schemaSnapshot"));frozen.put("version",rev.getString("schemaVersion"));return ApplymentDefinition.forActor(frozen,actor.manager());}
        JSONObject def=repo.one("SELECT * FROM t_pay_interface_define WHERE if_code=?",code);
        if(def==null||def.getIntValue("isSupportApplyment")!=1||def.getIntValue("state")!=1)throw new BizException("该渠道未开放进件");
        JSONObject published=ApplymentDefinition.validate(code,def.getString("applymentParams"),def.getString("applymentVersion"));return ApplymentDefinition.forActor(published,actor.manager());
    }
    public JSONObject configuredTemplate(String code) {
        JSONObject definition=repo.one("SELECT applyment_params,applyment_version FROM t_pay_interface_define WHERE if_code=?",code);
        if(definition==null)throw new BizException("支付接口不存在");
        return ApplymentDefinition.validate(code,definition.getString("applymentParams"),definition.getString("applymentVersion"));
    }
    public List<JSONObject> definitions() {return repo.rows("SELECT if_code,if_name FROM t_pay_interface_define WHERE is_support_applyment=1 ORDER BY if_code");}
    public List<JSONObject> channels(String appId,ApplymentActor actor) {
        JSONObject app=identity(appId,actor);List<JSONObject> result=new ArrayList<>();
        for(JSONObject def:repo.rows("SELECT if_code,if_name,icon,bg_color,state,is_isv_mode,applyment_desc,applyment_version FROM t_pay_interface_define WHERE is_support_applyment=1 ORDER BY if_code")) {
            String code=def.getString("ifCode"),reason=null;
            if(!ApplymentDefinition.installed(code))reason="尚未安装进件适配器";
            else if(def.getIntValue("state")!=1||def.getIntValue("isIsvMode")!=1)reason="支付接口未启用服务商模式";
            else {JSONObject cfg=repo.one("SELECT state FROM t_pay_interface_config WHERE info_type=1 AND info_id=? AND if_code=?",app.getString("isvNo"),code);if(cfg==null||cfg.getIntValue("state")!=1)reason="所属服务商未启用此渠道配置";else try{isvConfig(app);}catch(BizException e){reason="请先完善服务商渠道配置";}}
            JSONObject existing=repo.one("SELECT id,applyment_no,app_id FROM t_mch_applyment WHERE app_id=? AND if_code=? AND (active_slot=1 OR basic_state='APPROVED') ORDER BY id DESC LIMIT 1",appId,code);
            if(existing!=null){reason="当前应用已有该渠道记录，请继续当前应用的原记录";def.put("existingId",existing.getLongValue("id"));def.put("existingNo",existing.getString("applymentNo"));def.put("operation","CONTINUE");}
            else {
                JSONObject source=repo.one("SELECT * FROM t_mch_applyment WHERE mch_no=? AND isv_no=? AND if_code=? AND source_applyment_id IS NULL AND (active_slot=1 OR basic_state='APPROVED') ORDER BY CASE WHEN basic_state='APPROVED' AND busi_state='OPENED' AND sign_state='SIGNED' AND channel_mch_no IS NOT NULL AND channel_mch_no<>'' THEN 0 ELSE 1 END,id DESC LIMIT 1",app.getString("mchNo"),app.getString("isvNo"),code);
                if(source!=null){
                    def.put("sourceId",source.getLongValue("id"));def.put("sourceNo",source.getString("applymentNo"));def.put("sourceAppId",source.getString("appId"));
                    boolean reusable=accountReady(source)&&reason==null;
                    if(reusable)try{queryConfig(source);}catch(BizException e){reusable=false;}
                    def.put("canReuse",reusable);
                    def.put("operation",reason==null?(reusable?"CREATE_OR_REUSE":"CREATE"):"BLOCKED");
                    def.put("applymentDesc",reusable?"当前应用可新建独立进件，也可复用已有渠道账户":"当前应用可新建独立进件；其他应用的来源进件尚不可复用");
                }
            }
            def.put("available",reason==null);def.put("reason",reason);result.add(def);
        }return result;
    }
    public JSONObject application(String appId,ApplymentActor actor) {return identity(appId,actor);}
    public static boolean accountReady(JSONObject row) {return "APPROVED".equals(row.getString("basicState"))&&"OPENED".equals(row.getString("busiState"))&&"SIGNED".equals(row.getString("signState"))&&row.getString("channelMchNo")!=null&&!row.getString("channelMchNo").isBlank();}
    public void requireOriginal(JSONObject row) {if(row.get("sourceApplymentId")!=null)throw new BizException("这是应用账户复用记录，请到来源进件办理开户、业务、实名或资料变更");}
    public JSONObject sourceAccount(JSONObject row,ApplymentActor actor,boolean lock) {
        if(row.get("sourceApplymentId")==null)return row;
        JSONObject source=owned(row.getLongValue("sourceApplymentId"),actor,lock);requireOriginal(source);
        if(!Objects.equals(source.getString("mchNo"),row.getString("mchNo"))||!Objects.equals(source.getString("isvNo"),row.getString("isvNo"))||!Objects.equals(source.getString("ifCode"),row.getString("ifCode")))throw new BizException("复用来源与当前应用归属不一致");
        return source;
    }
    public List<JSONObject> apps(ApplymentActor actor, String search) {
        String sql = "SELECT a.app_id,a.app_name,a.mch_no,m.mch_name,m.isv_no FROM t_mch_app a JOIN t_mch_info m ON m.mch_no=a.mch_no JOIN t_isv_info i ON i.isv_no=m.isv_no WHERE a.state=1 AND m.state=1 AND i.state=1 AND m.type=2";
        List<Object> args = new ArrayList<>();
        if (!actor.manager()) { sql += " AND a.mch_no=?"; args.add(actor.mchNo()); }
        if (search != null && !search.isBlank()) {
            sql += " AND (a.app_id LIKE ? OR a.app_name LIKE ? OR m.mch_no LIKE ? OR m.mch_name LIKE ?)";
            String like = "%" + search.substring(0, Math.min(search.length(), 64)) + "%";
            args.add(like); args.add(like); args.add(like); args.add(like);
        }
        return repo.rows(sql + " ORDER BY a.created_at DESC LIMIT 100", args.toArray());
    }
    public JSONObject detail(long id, ApplymentActor actor) {
        JSONObject row = owned(id, actor, false);
        JSONObject account=sourceAccount(row,actor,false);
        JSONObject result = repo.one("SELECT " + PUBLIC_COLUMNS + " FROM t_mch_applyment WHERE id=?", id);
        JSONObject names=repo.one("SELECT m.mch_name,app.app_name,d.if_name FROM t_mch_info m LEFT JOIN t_mch_app app ON app.app_id=? LEFT JOIN t_pay_interface_define d ON d.if_code=? WHERE m.mch_no=?",row.getString("appId"),row.getString("ifCode"),row.getString("mchNo"));if(names!=null)result.putAll(names);
        result.put("wxConfigState",wechatConfigState(row));
        result.put("autoOpenBusiness", row.get("sourceApplymentId")==null && snapshot(row).getBooleanValue("autoOpenBusiness"));
        List<JSONObject> logs=repo.rows("SELECT id,event_type,summary,operator_sys_type,created_at,details_cipher FROM t_mch_applyment_log WHERE applyment_id=? ORDER BY id DESC LIMIT 100",id);
        for(JSONObject entry:logs){String cipher=entry.getString("detailsCipher");entry.remove("detailsCipher");if(cipher!=null)entry.put("review",JSON.parseObject(crypto.decrypt(cipher,"reviewLog:"+entry.getLongValue("id"))));}
        result.put("logs",logs);
        result.put("materials", repo.rows("SELECT id,file_type,media_type,size_bytes,state FROM t_mch_applyment_material WHERE applyment_id=? ORDER BY id", id));
        result.put("tasks", repo.rows("SELECT id,task_type,state,attempts,last_error_code,created_at FROM t_mch_applyment_task WHERE applyment_id=? ORDER BY id DESC LIMIT 20", id));
        if(row.get("sourceApplymentId")!=null) {
            result.put("sourceApplymentNo",account.getString("applymentNo"));result.put("sourceAppId",account.getString("appId"));result.put("sourceChanged",!Objects.equals(account.getString("channelMchNo"),row.getString("channelMchNo"))||!Objects.equals(account.getString("channelEnv"),row.getString("channelEnv")));
            for(String field:List.of("basicState","busiState","signState"))result.put(field,account.getString(field));
        }
        if (account.getString("resultCipher") != null) {
            JSONObject trusted = JSON.parseObject(crypto.decrypt(account.getString("resultCipher"), "result:" + account.getLongValue("id")));
            result.put("signLinks", trusted.getJSONArray("signLinks"));
            result.put("products", trusted.getJSONObject("products"));
            result.put("channelAuditState", trusted.getString("auditState"));
            result.put("agreements", trusted.getJSONArray("agreements"));
            result.put("realNameReasons", trusted.getJSONObject("realNameReasons"));
            result.put("realNameStates", trusted.getJSONObject("realNameStates"));
            result.put("confirmLinks", trusted.getJSONArray("confirmLinks"));
        }
        List<String> reasons=blockers(result);if(result.getBooleanValue("sourceChanged"))reasons.add("来源渠道账户或环境已变化，当前应用原配置已保留，请由运营重新核验");result.put("blockingReasons", reasons);
        return result;
    }
    public List<String> blockers(JSONObject row) {
        List<String> items = new ArrayList<>();
        if("PENDING".equals(row.getString("reviewState")))items.add("平台审核中，尚未向汇付提交本次资料");
        if("REJECTED".equals(row.getString("reviewState")))items.add("平台审核已驳回，请按原因修改后重新送审");
        if (!"APPROVED".equals(row.getString("basicState"))) items.add("开户尚未审核通过");
        if(row.containsKey("wxConfigState") && !Set.of("NOT_REQUIRED","SUCCESS").contains(row.getString("wxConfigState")))items.add("微信商户配置尚未核验成功");
        if (!"OPENED".equals(row.getString("busiState"))) items.add("业务开通申请尚未全部完成，各支付业务结果请查看上方渠道状态");
        if (!Set.of("SIGNED", "NOT_REQUIRED").contains(row.getString("signState"))) {
            JSONArray agreements=row.getJSONArray("agreements");
            boolean pending=agreements!=null && agreements.stream().anyMatch(value->"PENDING".equals(((JSONObject)value).getString("state")));
            items.add(pending?"汇付电子协议待签署，请在「签约与配置」查看各协议及签署入口":"汇付协议尚未确认全部签署完成");
        }
        if (!"SUCCESS".equals(row.getString("configState"))) items.add("支付参数尚未同步");
        items.add("支付方式授权/终端备案及费率请在应用支付配置中核验，通道需显式启用");
        return items;
    }
    public JSONObject form(long id, ApplymentActor actor) {
        JSONObject row = owned(id, actor, false);requireOriginal(row);
        JSONObject data = snapshot(row);
        if (!actor.manager()) {
            data.put("business",HuifupayMerchantBusiness.editable(data.getJSONObject("business")));
            data.remove("wxConfigBefore");
            for (String field : HuifupayApplymentSchema.OPERATOR_FIELDS) data.getJSONObject("basic").remove(field);
        }
        if(actor.manager()&&"PENDING".equals(row.getString("reviewState"))) {
            JSONObject configured=repo.one("SELECT if_params FROM t_pay_interface_config WHERE info_type=1 AND info_id=? AND if_code=?",row.getString("isvNo"),row.getString("ifCode"));
            JSONObject config=configured==null?new JSONObject():JSON.parseObject(configured.getString("ifParams")),business=data.getJSONObject("business");
            if(config==null)config=new JSONObject();
            for(String name:List.of("ali_conf_list","wx_conf_list"))if(business!=null&&business.containsKey(name)) {
                String rate=config.getString("ali_conf_list".equals(name)?"applymentAliFeeRate":"applymentWxFeeRate");
                if(rate==null||rate.isBlank())continue;
                JSONArray entries=JSON.parseArray(business.getString(name));
                for(Object item:entries){JSONObject entry=(JSONObject)item;if(entry.getString("fee_rate")==null||entry.getString("fee_rate").isBlank())entry.put("fee_rate",rate);}
                business.put(name,entries.toJSONString());
            }
        }
        log(id, "VIEW_FORM", "查看受控进件资料", actor);
        return data;
    }
    public List<JSONObject> channelMessages(long id, ApplymentActor actor) {
        owned(id, actor, false);
        List<JSONObject> result = new ArrayList<>();
        for (JSONObject task : repo.rows("SELECT id,task_type,result_cipher,created_at FROM t_mch_applyment_task WHERE applyment_id=? AND result_cipher IS NOT NULL ORDER BY id DESC LIMIT 20", id)) {
            JSONObject message = JSON.parseObject(crypto.decrypt(task.getString("resultCipher"), "taskResult:" + task.getLongValue("id")));
            message.put("taskType", task.getString("taskType")); message.put("createdAt", task.get("createdAt")); result.add(message);
        }
        log(id, "VIEW_MESSAGES", "查看受控渠道处理说明", actor);
        return result;
    }
    public JSONObject snapshot(JSONObject row) {
        JSONObject rev = repo.one("SELECT payload_cipher FROM t_mch_applyment_revision WHERE applyment_id=? AND revision_no=?", row.getLongValue("id"), row.getIntValue("currentRevision"));
        return JSON.parseObject(crypto.decrypt(rev.getString("payloadCipher"), revisionContext(row.getLongValue("id"), row.getIntValue("currentRevision"))));
    }
    private JSONObject identity(String appId, ApplymentActor actor) {
        JSONObject app = repo.one("SELECT a.app_id,a.mch_no,m.isv_no,m.type,m.state AS mch_state,a.state AS app_state,i.state AS isv_state FROM t_mch_app a JOIN t_mch_info m ON m.mch_no=a.mch_no JOIN t_isv_info i ON i.isv_no=m.isv_no WHERE a.app_id=?", appId);
        if (app == null || (!actor.manager() && !Objects.equals(actor.mchNo(), app.getString("mchNo")))) throw new BizException("应用不存在或无权操作");
        if (app.getIntValue("type") != CS.MCH_TYPE_ISVSUB || app.getIntValue("mchState") != 1 || app.getIntValue("appState") != 1 || app.getIntValue("isvState") != 1)
            throw new BizException("请选择启用的服务商特约商户应用");
        return app;
    }
    public void currentIdentity(JSONObject row) {
        JSONObject app = identity(row.getString("appId"), new ApplymentActor("MCH", 0L, row.getString("mchNo")));
        if (!Objects.equals(app.getString("isvNo"), row.getString("isvNo"))) throw new BizException("商户服务商归属已变更，禁止继续提交或同步");
    }
    public JSONObject isvConfig(JSONObject row) {
        currentIdentity(row);
        return channelConfig(row, true);
    }
    public JSONObject queryConfig(JSONObject row) {
        // 已停用应用仍须核对在途申请，但不允许使用已变更的服务商关系。
        JSONObject owner = repo.one("SELECT isv_no FROM t_mch_info WHERE mch_no=?", row.getString("mchNo"));
        if (owner == null || !Objects.equals(owner.getString("isvNo"), row.getString("isvNo"))) throw new BizException("服务商归属已变更");
        return channelConfig(row, false);
    }
    private JSONObject channelConfig(JSONObject row, boolean active) {
        JSONObject cfg = repo.one("SELECT c.if_params,c.state,d.state AS define_state FROM t_pay_interface_config c JOIN t_pay_interface_define d ON c.if_code=d.if_code WHERE c.info_type=1 AND c.info_id=? AND c.if_code='huifupay'", row.getString("isvNo"));
        if (cfg == null || (active && (cfg.getIntValue("state") != 1 || cfg.getIntValue("defineState") != 1))) throw new BizException("请先启用汇付斗拱服务商配置");
        JSONObject data = JSON.parseObject(cfg.getString("ifParams"));
        HuifupayApplymentSchema.require(data, "sysId", "productId", "privateKey", "huifuPublicKey");
        String env = environment(data);
        if (row.getString("channelEnv") != null && !env.equals(row.getString("channelEnv"))) throw new BizException("渠道系统号、产品或网关已变更，请核对原申请环境");
        return data;
    }
    public static String environment(JSONObject config) {
        return ApplymentCrypto.digest(config.getString("sysId") + ":" + config.getString("productId") + ":" + (config.getString("gatewayUrl") == null || config.getString("gatewayUrl").isBlank() ? "https://api.huifu.com" : config.getString("gatewayUrl")));
    }
    @Transactional(rollbackFor = Exception.class)
    public JSONObject save(Long id, JSONObject request, ApplymentActor actor) {
        if(id!=null)requireOriginal(owned(id,actor,false));
        String code=id==null?request.getString("ifCode"):owned(id,actor,false).getString("ifCode");if(code==null)code="huifupay";
        if(!ApplymentDefinition.installed(code))throw new BizException("该渠道尚未安装进件适配器");
        JSONObject fullSchema=schema(code,id,new ApplymentActor("MGR",actor.userId(),null));
        JSONObject published=ApplymentDefinition.forActor(fullSchema,actor.manager());
        if(request.getString("ifCode")!=null&&!code.equals(request.getString("ifCode")))throw new BizException("不能变更原申请的支付渠道");
        if (!published.getString("version").equals(request.getString("schemaVersion"))) throw new BizException("进件表单版本已更新，请刷新页面");
        String type = request.getString("merchantType");
        if (!Set.of("ENT", "INDV").contains(type == null ? "" : type)) throw new BizException("商户主体类型无效");
        JSONObject basic = HuifupayApplymentSchema.normalize(type, request.getJSONObject("basic"), false);
        if (!actor.manager() && basic.keySet().stream().anyMatch(HuifupayApplymentSchema.OPERATOR_FIELDS::contains))
            throw new BizException("结算费用及额外产品开通配置需由运营确认");
        JSONObject business = HuifupayApplymentSchema.normalize("BUSINESS", request.getJSONObject("business") == null ? new JSONObject() : request.getJSONObject("business"), false);
        JSONObject wxConfig=request.containsKey("wxMerchantConfig")?HuifupayWechatConfig.normalize(request.getJSONObject("wxMerchantConfig")):null;
        JSONObject wxBefore=null;
        JSONObject row;
        int revision = 1;
        boolean autoOpen = !actor.manager() || request.getBooleanValue("autoOpenBusiness");
        if (id == null) {
            JSONObject app = identity(request.getString("appId"), actor);
            // 按应用防重；与复用操作共用商户行锁，防止同一应用并发创建。
            repo.one("SELECT mch_no FROM t_mch_info WHERE mch_no=? FOR UPDATE", app.getString("mchNo"));
            if (repo.one("SELECT id FROM t_mch_applyment WHERE app_id=? AND if_code=? AND (active_slot=1 OR basic_state='APPROVED') LIMIT 1", app.getString("appId"), code) != null)
                throw new BizException("当前应用已有该渠道记录，请继续当前应用的原记录");
            JSONObject cfg = isvConfig(app);
            id = repo.insert("INSERT INTO t_mch_applyment (applyment_no,mch_no,app_id,isv_no,merchant_type,channel_env,created_uid,created_sys_type) VALUES (?,?,?,?,?,?,?,?)",
                    number("AP"), app.getString("mchNo"), app.getString("appId"), app.getString("isvNo"), type, environment(cfg), actor.userId(), actor.sysType());
            row = internal(id);
        } else {
            row = owned(id, actor, true); expectVersion(row, request); currentIdentity(row);
            if("PENDING".equals(row.getString("reviewState")))throw new BizException("平台审核中，当前提交版本已锁定，请等待审核结果");
            if (!Objects.equals(row.getString("appId"), request.getString("appId")) || !Objects.equals(type, row.getString("merchantType"))) throw new BizException("提交后不能变更应用或主体类型");
            if (!Set.of("DRAFT", "REJECTED", "APPROVED").contains(row.getString("basicState")) || Set.of("QUEUED", "REVIEWING", "UNKNOWN", "OPENED").contains(row.getString("busiState")))
                throw new BizException("当前申请不可编辑，请先查询办理结果");
            JSONObject previous = snapshot(row);
            if(wxConfig==null && previous.containsKey("wxMerchantConfig")) {wxConfig=previous.getJSONObject("wxMerchantConfig");wxBefore=previous.getJSONObject("wxConfigBefore");}
            if (!actor.manager()) for (String field : HuifupayApplymentSchema.OPERATOR_FIELDS)
                if (previous.getJSONObject("basic").containsKey(field)) basic.put(field, previous.getJSONObject("basic").get(field));
            if ("APPROVED".equals(row.getString("basicState")) && !Objects.equals(previous.getJSONObject("basic"), basic)) throw new BizException("已通过的开户资料不能覆盖，请使用渠道资料变更流程");
            revision = row.getIntValue("currentRevision") + 1;
            repo.jdbc().update("UPDATE t_mch_applyment SET current_revision=?,review_state='DRAFT',review_action=NULL,review_revision=NULL,review_reason=NULL,reviewed_uid=NULL,reviewed_at=NULL,version=version+1 WHERE id=?", revision, id);
        }
        if(!actor.manager()) business=HuifupayMerchantBusiness.prepare(business,isvConfig(row),false);
        JSONObject payload = new JSONObject(); payload.put("basic", basic); payload.put("business", business);
        payload.put("merchantType", type); payload.put("appId", row.getString("appId"));
        payload.put("autoOpenBusiness", autoOpen);
        if(wxConfig!=null) {
            payload.put("wxMerchantConfig",wxConfig);
            wxBefore=currentWechatIds(row.getString("appId"));
            payload.put("wxConfigBefore",wxBefore);
        }
        repo.jdbc().update("INSERT INTO t_mch_applyment_revision (applyment_id,revision_no,schema_version,payload_cipher,payload_hash,schema_snapshot) VALUES (?,?,?,?,?,?)",
                id, revision, published.getString("version"), crypto.encrypt(payload.toJSONString(), revisionContext(id, revision)), ApplymentCrypto.digest(payload.toJSONString()),
                fullSchema.toJSONString());
        log(id, "SAVE", "保存进件资料版本 " + revision, actor);
        return detail(id, actor);
    }
    public static String revisionContext(long id, int revision) { return "revision:" + id + ":" + revision; }
    public static String number(String prefix) { return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 30); }
    private static void expectVersion(JSONObject row, JSONObject command) {
        if (command.getLong("version") == null || command.getLongValue("version") != row.getLongValue("version")) throw new BizException("记录已更新，请刷新后重试");
    }
    @Transactional(rollbackFor = Exception.class)
    public JSONObject command(long id, String action, JSONObject command, ApplymentActor actor) {
        JSONObject initial=owned(id,actor,false);
        if(initial.get("sourceApplymentId")!=null) {
            if(!"QUERY".equals(action))throw new BizException("应用复用记录不能重新开户或开通业务，请到来源进件操作");
            expectVersion(initial,command);JSONObject source=sourceAccount(initial,actor,false);JSONObject query=new JSONObject();query.put("version",source.getLongValue("version"));command(source.getLongValue("id"),"QUERY",query,actor);
            log(id,"QUERY_SOURCE","已受理来源账户查询，原申请及目标应用保持独立",actor);return detail(id,actor);
        }

        JSONObject row = owned(id, actor, true); expectVersion(row, command);
        if(Set.of("QUERY","RECOVER").contains(action))queryConfig(row);else {currentIdentity(row);isvConfig(row);}
        if ("CLOSE".equals(action)) {
            if ("PENDING".equals(row.getString("reviewState"))) throw new BizException("平台审核中，不能关闭申请");
            if (!"DRAFT".equals(row.getString("basicState"))) throw new BizException("仅能关闭尚未提交的草稿，不能撤销上游开户");
            repo.jdbc().update("UPDATE t_mch_applyment SET basic_state='CLOSED',active_slot=NULL,version=version+1 WHERE id=?", id);
        } else if ("QUERY".equals(action)) {
            if (row.getString("channelMchNo") == null || row.getString("channelMchNo").isBlank()) throw new BizException("暂无汇付商户号；提交未知时请由运营核验原流水，禁止重复开户");
            enqueue(row, "QUERY", "query:" + id + ":" + System.currentTimeMillis() / 30000, new JSONObject());
        } else if ("RECOVER".equals(action)) {
            if (!actor.manager() || !"UNKNOWN".equals(row.getString("basicState"))) throw new BizException("仅运营可核验开户未知的原申请");
            HuifupayApplymentSchema.require(command, "huifuId", "applyNo");
            JSONObject candidate = new JSONObject(); candidate.put("huifuId", command.getString("huifuId")); candidate.put("applyNo", command.getString("applyNo"));
            enqueue(row, "RECOVER", "recover:" + id + ":" + System.currentTimeMillis() / 30000, candidate);
        } else if ("SUBMIT".equals(action) || "OPEN".equals(action)) {
            boolean open = "OPEN".equals(action);
            if (open ? !"APPROVED".equals(row.getString("basicState")) || !Set.of("NOT_STARTED", "REJECTED").contains(row.getString("busiState")) : !Set.of("DRAFT", "REJECTED").contains(row.getString("basicState")))
                throw new BizException("当前状态不允许提交；已发出的申请应先查询原结果");
            if("PENDING".equals(row.getString("reviewState")))throw new BizException("本申请正在平台审核，请通过审核入口处理，不能重复提交");
            JSONObject frozen=snapshot(row);
            if(!actor.manager()) {
                // 商户只送平台审核；费率与上游回调配置不阻止送审，也不创建任何渠道任务。
                HuifupayApplymentSchema.normalize(row.getString("merchantType"),frozen.getJSONObject("basic"),true);
                HuifupayApplymentSchema.reviewBusiness(frozen.getJSONObject("business"));
                HuifupayWechatFeeRules.normalize(frozen.getJSONObject("business"),frozen.getJSONObject("basic"),row.getString("merchantType"),false);
                HuifupayWechatConfig.validateScenes(frozen.getJSONObject("business"));HuifupayWechatConfig.plan(frozen,true);
                validateStoredMaterials(id,frozen.getJSONObject("basic"));validateStoredMaterials(id,frozen.getJSONObject("business"));
                repo.jdbc().update("UPDATE t_mch_applyment SET review_state='PENDING',review_action=?,review_revision=current_revision,review_reason=NULL,reviewed_uid=NULL,reviewed_at=NULL,version=version+1 WHERE id=?",action,id);
                repo.jdbc().update("UPDATE t_mch_applyment_revision SET frozen_at=COALESCE(frozen_at,CURRENT_TIMESTAMP(3)) WHERE applyment_id=? AND revision_no=?",id,row.getIntValue("currentRevision"));
                log(id,"REVIEW_SUBMIT",open?"业务开通资料已提交平台审核":"进件资料已提交平台审核",actor);
                return detail(id,actor);
            }
            notificationUrl();
            if(open||frozen.getBooleanValue("autoOpenBusiness")) HuifupayWechatFeeRules.normalize(frozen.getJSONObject("business"),frozen.getJSONObject("basic"),row.getString("merchantType"),true);
            HuifupayWechatConfig.validateScenes(frozen.getJSONObject("business"));
            HuifupayWechatConfig.plan(frozen,true);
            JSONObject data = HuifupayApplymentSchema.normalize(open ? "BUSINESS" : row.getString("merchantType"), snapshot(row).getJSONObject(open ? "business" : "basic"), true);
            if (!open && snapshot(row).getBooleanValue("autoOpenBusiness")) {
                JSONObject business = HuifupayApplymentSchema.normalize("BUSINESS", snapshot(row).getJSONObject("business"), true);
                validateStoredMaterials(id, business);
            }
            String dedup = action + ":" + id + ":" + row.getIntValue("currentRevision");
            if (repo.one("SELECT id FROM t_mch_applyment_task WHERE dedup_key=?", dedup) != null) {
                if (!open || !"REJECTED".equals(row.getString("busiState")))
                    throw new BizException("本版本已提交，请修改并保存新版本后再提交");
                // 明确失败的业务开通可重试同一资料；行锁和 version 阻止重复点击。
                dedup += ":retry:" + row.getLongValue("version");
            }
            if(open)data=HuifupayWechatFeeRules.normalize(data,frozen.getJSONObject("basic"),row.getString("merchantType"),true);
            validateStoredMaterials(id, data);
            if (open && row.getString("busiApplyNo") != null) data.put("_modify", true);
            repo.jdbc().update("UPDATE t_mch_applyment SET review_state='APPROVED',review_revision=current_revision,reviewed_uid=?,reviewed_at=CURRENT_TIMESTAMP(3) WHERE id=?",actor.userId(),id);
            queueMaterials(row,frozen);
            long submittedTask=enqueue(row, open ? "OPEN" : "SUBMIT", dedup, data);
            repo.jdbc().update("UPDATE t_mch_applyment_task SET state='WAIT_MATERIAL' WHERE id=?",submittedTask);
            repo.jdbc().update("UPDATE t_mch_applyment_revision SET frozen_at=COALESCE(frozen_at,CURRENT_TIMESTAMP(3)) WHERE applyment_id=? AND revision_no=?", id, row.getIntValue("currentRevision"));
            repo.jdbc().update("UPDATE t_mch_applyment SET " + (open ? "busi_state" : "basic_state") + "='QUEUED'," + (open ? "busi_apply_no=NULL," : "basic_apply_no=NULL,") + "version=version+1,last_error_code=NULL WHERE id=?", id);
        } else throw new BizException("不支持的进件操作");
        log(id, action, "操作已受理", actor);
        return detail(id, actor);
    }
    /** 平台审核只处理当前送审版本，任何过期审核、跨端调用都会失败。 */
    @Transactional(rollbackFor=Exception.class)
    public JSONObject review(long id,JSONObject command,ApplymentActor actor) {
        if(!actor.manager())throw new BizException("仅运营可审核进件");
        JSONObject row=owned(id,actor,true);requireOriginal(row);expectVersion(row,command);
        if(!"PENDING".equals(row.getString("reviewState"))||row.getIntValue("reviewRevision")!=row.getIntValue("currentRevision"))throw new BizException("当前没有可审核的提交版本");
        String decision=command.getString("decision"),reason=command.getString("reason");
        if(reason!=null)reason=reason.trim();
        if(reason!=null&&reason.length()>1000)throw new BizException("审核说明最多1000字");
        if("REJECT".equals(decision)) {
            if(reason==null||reason.isBlank())throw new BizException("请填写驳回原因");
            repo.jdbc().update("UPDATE t_mch_applyment SET review_state='REJECTED',review_reason=?,reviewed_uid=?,reviewed_at=CURRENT_TIMESTAMP(3),version=version+1 WHERE id=?",reason,actor.userId(),id);
            reviewLog(id,"REJECT",reason,row.getIntValue("currentRevision"),null,actor);return detail(id,actor);
        }
        if(!"APPROVE".equals(decision))throw new BizException("请选择有效的审核决定");
        currentIdentity(row);isvConfig(row);
        JSONObject payload=snapshot(row);
        JSONObject business=command.containsKey("business")?command.getJSONObject("business"):payload.getJSONObject("business");
        payload.put("business",HuifupayWechatFeeRules.normalize(HuifupayApplymentSchema.normalize("BUSINESS",business,true),payload.getJSONObject("basic"),row.getString("merchantType"),true));
        if(command.containsKey("wxMerchantConfig"))payload.put("wxMerchantConfig",HuifupayWechatConfig.normalize(command.getJSONObject("wxMerchantConfig")));
        HuifupayWechatConfig.validateScenes(payload.getJSONObject("business"));HuifupayWechatConfig.plan(payload,true);
        if(payload.containsKey("wxMerchantConfig"))payload.put("wxConfigBefore",currentWechatIds(row.getString("appId")));
        int revision=row.getIntValue("currentRevision")+1;
        JSONObject previous=repo.one("SELECT schema_version,schema_snapshot FROM t_mch_applyment_revision WHERE applyment_id=? AND revision_no=?",id,row.getIntValue("currentRevision"));
        repo.jdbc().update("INSERT INTO t_mch_applyment_revision (applyment_id,revision_no,schema_version,schema_snapshot,payload_cipher,payload_hash,frozen_at) VALUES (?,?,?,?,?,?,CURRENT_TIMESTAMP(3))",id,revision,previous.getString("schemaVersion"),previous.getString("schemaSnapshot"),crypto.encrypt(payload.toJSONString(),revisionContext(id,revision)),ApplymentCrypto.digest(payload.toJSONString()));
        repo.jdbc().update("UPDATE t_mch_applyment SET current_revision=?,review_revision=?,review_state='APPROVED',review_reason=?,reviewed_uid=?,reviewed_at=CURRENT_TIMESTAMP(3),version=version+1 WHERE id=?",revision,revision,reason,actor.userId(),id);
        reviewLog(id,"APPROVE",reason,row.getIntValue("currentRevision"),revision,actor);
        JSONObject next=new JSONObject();next.put("version",internal(id).getLongValue("version"));
        return command(id,row.getString("reviewAction"),next,actor);
    }

    public boolean autoOpenRequested(long id) {
        JSONObject row=internal(id);
        return row!=null && row.get("sourceApplymentId")==null && snapshot(row).getBooleanValue("autoOpenBusiness");
    }
    /** 调用方持有进件行锁，与可信开户结果在同一事务内提交。只自动开通首次业务。 */
    public void autoOpenAfterApproval(JSONObject row) {
        if(!"APPROVED".equals(row.getString("reviewState")) || row.getIntValue("reviewRevision")!=row.getIntValue("currentRevision") || row.get("sourceApplymentId")!=null || !"APPROVED".equals(row.getString("basicState"))
                || !"NOT_STARTED".equals(row.getString("busiState")) || row.getString("channelMchNo")==null
                || row.getString("channelMchNo").isBlank()) return;
        JSONObject payload=snapshot(row);
        if(!payload.getBooleanValue("autoOpenBusiness")) return;
        try { HuifupayWechatConfig.validateScenes(payload.getJSONObject("business"));
            HuifupayWechatFeeRules.normalize(payload.getJSONObject("business"),payload.getJSONObject("basic"),row.getString("merchantType"),true);
        }
        catch(BizException unsupported) {
            repo.jdbc().update("UPDATE t_mch_applyment SET busi_state='REJECTED',last_error_code='INVALID_WECHAT_BUSINESS',version=version+1 WHERE id=?",row.getLongValue("id"));
            log(row.getLongValue("id"),"AUTO_OPEN_BLOCKED","原支付场景或微信费率规则不可用，请编辑业务配置并重新审核",new ApplymentActor("SYSTEM",0L,row.getString("mchNo")));return;
        }
        JSONObject rev=repo.one("SELECT frozen_at FROM t_mch_applyment_revision WHERE applyment_id=? AND revision_no=?",row.getLongValue("id"),row.getIntValue("currentRevision"));
        if(rev==null || rev.get("frozenAt")==null) return;
        String dedup="OPEN:"+row.getLongValue("id")+":"+row.getIntValue("currentRevision");
        if(repo.one("SELECT id FROM t_mch_applyment_task WHERE dedup_key=?",dedup)!=null) return;
        JSONObject data=HuifupayWechatFeeRules.normalize(HuifupayApplymentSchema.normalize("BUSINESS",payload.getJSONObject("business"),true),payload.getJSONObject("basic"),row.getString("merchantType"),true);
        validateStoredMaterials(row.getLongValue("id"),data);
        queueMaterials(row,payload);
        long openedTask=enqueue(row,"OPEN",dedup,data);
        repo.jdbc().update("UPDATE t_mch_applyment_task SET state='WAIT_MATERIAL' WHERE id=?",openedTask);
        repo.jdbc().update("UPDATE t_mch_applyment SET busi_state='QUEUED',last_error_code=NULL,version=version+1 WHERE id=?",row.getLongValue("id"));
        log(row.getLongValue("id"),"AUTO_OPEN","开户已确认通过，按提交时确认的配置自动申请业务开通",new ApplymentActor("SYSTEM",0L,row.getString("mchNo")));
    }
    public JSONObject currentWechatIds(String appId) {
        JSONObject cfg=repo.one("SELECT if_params FROM t_pay_interface_config WHERE info_type=3 AND info_id=? AND if_code='huifupay'",appId);
        JSONObject values=cfg==null?new JSONObject():JSON.parseObject(cfg.getString("ifParams")),result=new JSONObject();
        if(values==null)values=new JSONObject();
        for(String key:List.of("wxAppId","wxLiteAppId"))result.put(key,values.getString(key));
        return result;
    }
    public String wechatConfigState(JSONObject row) {
        if(row.get("sourceApplymentId")!=null || HuifupayWechatConfig.plan(snapshot(row),false).isEmpty())return "NOT_REQUIRED";
        List<JSONObject> tasks=repo.rows("SELECT state FROM t_mch_applyment_task WHERE applyment_id=? AND revision_no=? AND task_type='WX_CONFIG'",row.getLongValue("id"),row.getIntValue("currentRevision"));
        if(tasks.isEmpty())return "NOT_STARTED";
        for(String state:List.of("FAILED","UNKNOWN","RUNNING","QUEUED","REVIEWING"))if(tasks.stream().anyMatch(task->state.equals(task.getString("state"))))return state;
        return tasks.size()==HuifupayWechatConfig.plan(snapshot(row),false).size()?"SUCCESS":"NOT_STARTED";
    }
    public boolean wechatConfigReady(JSONObject row) {return Set.of("NOT_REQUIRED","SUCCESS").contains(wechatConfigState(row));}
    /** 微信配置只依赖微信业务开通，不依赖其他产品及汇付电子协议；部分完成的结果必须属于当前版本。 */
    public boolean wechatBusinessOpened(JSONObject row) {
        if(row.get("sourceApplymentId")!=null || !"APPROVED".equals(row.getString("basicState")))return false;
        if("OPENED".equals(row.getString("busiState")))return true;
        if(!"REVIEWING".equals(row.getString("busiState")) || row.getString("resultCipher")==null)return false;
        JSONObject result=JSON.parseObject(crypto.decrypt(row.getString("resultCipher"),"result:"+row.getLongValue("id")));
        return result.getIntValue("businessRevision")==row.getIntValue("currentRevision")
                && result.getJSONObject("products")!=null && "OPENED".equals(result.getJSONObject("products").getString("WX"));
    }
    public void enqueueWechatConfigs(JSONObject row) {
        if(!wechatBusinessOpened(row))return;
        for(JSONObject data:HuifupayWechatConfig.plan(snapshot(row),true)) {
            String key="WX_CONFIG:"+row.getLongValue("id")+":"+row.getIntValue("currentRevision")+":"+ApplymentCrypto.digest(data.toJSONString());
            long task=enqueue(row,"WX_CONFIG",key,data);
            JSONObject current=repo.one("SELECT state FROM t_mch_applyment_task WHERE id=?",task);
            if(Set.of("UNKNOWN","REVIEWING").contains(current.getString("state")))enqueueWechatQuery(row,task);
        }
    }
    public void enqueueWechatQuery(JSONObject row,long task) {
        JSONObject request=new JSONObject();request.put("sourceTaskId",task);
        long query=enqueue(row,"WX_CONFIG_QUERY","wxQuery:"+task,request);
        repo.jdbc().update("UPDATE t_mch_applyment_task SET state='QUEUED',attempts=0,last_error_code=NULL WHERE id=? AND state='FAILED'",query);
    }
    @Transactional(rollbackFor = Exception.class)
    public long enqueue(JSONObject row, String type, String dedup, JSONObject data) {
        requireOriginal(row);
        JSONObject existing = repo.one("SELECT id FROM t_mch_applyment_task WHERE dedup_key=?", dedup);
        if (existing != null) return existing.getLongValue("id");
        long task = repo.insert("INSERT INTO t_mch_applyment_task (applyment_id,revision_no,task_type,dedup_key,req_seq_id,req_date) VALUES (?,?,?,?,?,?)",
                row.getLongValue("id"), row.getIntValue("currentRevision"), type, dedup, number("AR"), LocalDate.now(ZoneId.of("Asia/Shanghai")).format(DateTimeFormatter.BASIC_ISO_DATE));
        repo.jdbc().update("UPDATE t_mch_applyment_task SET request_cipher=? WHERE id=?", crypto.encrypt(data.toJSONString(), "task:" + task), task);
        return task;
    }
    private Set<Long> storedReferences(long id,Object value) {
        Set<Long> references=new LinkedHashSet<>();collectReferences(id,value,references);return references;
    }
    private void collectReferences(long id,Object value,Set<Long> references) {
        if(value instanceof JSONObject object) {
            for(String key:object.keySet()) {
                Object child=object.get(key);
                if(child!=null&&isMaterialField(key)&&!child.toString().matches("material:[0-9]+"))throw new BizException("请通过本申请上传材料："+key);
                collectReferences(id,child,references);
            }
        } else if(value instanceof JSONArray array)for(Object child:array)collectReferences(id,child,references);
        else if(value instanceof String text) {
            if(text.startsWith("{")||text.startsWith("["))collectReferences(id,JSON.parse(text),references);
            else if(text.matches("material:[0-9]+")) {
                long material=Long.parseLong(text.substring(9));
                JSONObject row=repo.one("SELECT id,state FROM t_mch_applyment_material WHERE id=? AND applyment_id=?",material,id);
                if(row==null)throw new BizException("材料不存在或不属于当前申请");
                if("FAILED".equals(row.getString("state")))throw new BizException("材料上传失败，请替换材料后重新提交审核");
                references.add(material);
            }
        }
    }
    private void validateStoredMaterials(long id,JSONObject data) {storedReferences(id,data);}
    private void queueMaterials(JSONObject row,JSONObject payload) {
        long id=row.getLongValue("id");
        for(long material:storedReferences(id,payload)) {
            JSONObject record=repo.one("SELECT state FROM t_mch_applyment_material WHERE id=?",material);
            if("SUCCESS".equals(record.getString("state")))continue;
            JSONObject data=new JSONObject();data.put("materialId",material);
            enqueue(row,"MATERIAL","material:"+material,data);
            repo.jdbc().update("UPDATE t_mch_applyment_material SET state='QUEUED' WHERE id=?",material);
        }
    }
    /** 审核后的开户/开通等待材料成功；等待和本地失败不能误判为渠道受理未知。 */
    @Transactional(rollbackFor=Exception.class)
    public boolean activateSubmission(long taskId) {
        JSONObject initial=repo.one("SELECT applyment_id FROM t_mch_applyment_task WHERE id=?",taskId);if(initial==null)return false;
        JSONObject row=repo.one("SELECT * FROM t_mch_applyment WHERE id=? FOR UPDATE",initial.getLongValue("applymentId"));
        JSONObject task=repo.one("SELECT * FROM t_mch_applyment_task WHERE id=? FOR UPDATE",taskId);
        if(!"WAIT_MATERIAL".equals(task.getString("state")))return "QUEUED".equals(task.getString("state"));
        if(!"APPROVED".equals(row.getString("reviewState"))||row.getIntValue("reviewRevision")!=task.getIntValue("revisionNo")||row.getIntValue("currentRevision")!=task.getIntValue("revisionNo")) {
            repo.jdbc().update("UPDATE t_mch_applyment_task SET state='CANCELED',last_error_code='REVIEW_VERSION_CHANGED' WHERE id=?",taskId);return false;
        }
        JSONObject data=JSON.parseObject(crypto.decrypt(task.getString("requestCipher"),"task:"+taskId));
        try {
            for(long material:storedReferences(row.getLongValue("id"),data)) {
                if(!"SUCCESS".equals(repo.one("SELECT state FROM t_mch_applyment_material WHERE id=?",material).getString("state"))) {
                    repo.jdbc().update("UPDATE t_mch_applyment_task SET next_run_at=TIMESTAMPADD(SECOND,5,CURRENT_TIMESTAMP(3)) WHERE id=?",taskId);return false;
                }
            }
            resolveMaterials(row.getLongValue("id"),data);
        }catch(BizException failure) {
            repo.jdbc().update("UPDATE t_mch_applyment_task SET state='FAILED',last_error_code='LOCAL_MATERIAL_FAILED' WHERE id=?",taskId);
            String column="OPEN".equals(task.getString("taskType"))?"busi_state":"basic_state";
            repo.jdbc().update("UPDATE t_mch_applyment SET "+column+"='REJECTED',last_error_code='LOCAL_MATERIAL_FAILED',version=version+1 WHERE id=?",row.getLongValue("id"));
            log(row.getLongValue("id"),"MATERIAL_BLOCKED","材料处理失败，尚未向渠道提交本次开户或业务开通",new ApplymentActor("SYSTEM",0L,row.getString("mchNo")));return false;
        }
        repo.jdbc().update("UPDATE t_mch_applyment_task SET request_cipher=?,state='QUEUED' WHERE id=?",crypto.encrypt(data.toJSONString(),"task:"+taskId),taskId);return true;
    }
    public void resolveMaterials(long id, JSONObject data) {
        // 顶层证照和 JSON 扩展材料都必须从本单上传记录解析，不接受外部材料编号。
        for (String key : new ArrayList<>(data.keySet())) {
            Object value = data.get(key);
            if (value instanceof String text && (text.startsWith("{") || text.startsWith("["))) {
                Object nested = JSON.parse(text); resolveNestedMaterials(id, nested); data.put(key, JSON.toJSONString(nested));
            } else if (isMaterialField(key)) data.put(key, materialReference(id, key, value.toString()));
        }
    }
    private boolean isMaterialField(String key) { return key.endsWith("_pic") || Set.of("file_id", "pic_id", "pic_file_id").contains(key); }
    private String materialReference(long id, String key, String ref) {
        if (!ref.matches("material:[0-9]+")) throw new BizException("请通过本申请上传材料：" + key);
        JSONObject material = repo.one("SELECT channel_file_id,state FROM t_mch_applyment_material WHERE id=? AND applyment_id=?", Long.parseLong(ref.substring(9)), id);
        if (material == null || !"SUCCESS".equals(material.getString("state")) || material.getString("channelFileId")==null || material.getString("channelFileId").isBlank()) throw new BizException("材料尚未上传至汇付，请稍后查询");
        return material.getString("channelFileId");
    }
    public String realNameMaterial(long id, String ref) {
        if (ref.startsWith("material:")) return materialReference(id, "实名认证材料", ref);
        JSONObject material = repo.one("SELECT id FROM t_mch_applyment_material WHERE applyment_id=? AND state='SUCCESS' AND channel_file_id=?", id, ref);
        if (material == null) throw new BizException("请使用本申请上传成功的实名认证材料");
        return ref;
    }
    private void resolveNestedMaterials(long id, Object nested) {
        if (nested instanceof JSONObject object) for (String key : new ArrayList<>(object.keySet())) {
            Object value = object.get(key);
            if (value instanceof JSONObject || value instanceof JSONArray) resolveNestedMaterials(id, value);
            else if(value instanceof String text && (text.startsWith("{")||text.startsWith("["))) {
                Object child=JSON.parse(text);resolveNestedMaterials(id,child);object.put(key,JSON.toJSONString(child));
            }
            else if (value != null && (isMaterialField(key) || value.toString().startsWith("material:"))) object.put(key, materialReference(id, key, value.toString()));
        }
        else if (nested instanceof JSONArray list) for (Object item : list) resolveNestedMaterials(id, item);
    }
    @Transactional(rollbackFor = Exception.class)
    public JSONObject material(long id, String fileType, byte[] bytes, String mediaType, ApplymentActor actor) {
        JSONObject row = owned(id, actor, true); requireOriginal(row); currentIdentity(row);
        if("PENDING".equals(row.getString("reviewState")))throw new BizException("平台审核中，不能替换材料");
        if (repo.jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_material WHERE applyment_id=?", Long.class, id) >= 64)
            throw new BizException("本申请材料数量已达上限，请联系运营处理");
        if (!Set.of("DRAFT", "REJECTED", "APPROVED").contains(row.getString("basicState"))) throw new BizException("当前申请不允许上传资料");
        if (!fileType.matches("F[0-9]{2,4}") || bytes.length == 0 || bytes.length > 2 * 1024 * 1024 || !Set.of("image/jpeg", "image/png", "image/bmp").contains(mediaType))
            throw new BizException("仅支持 2MB 以内的 JPG/PNG/BMP 图片及有效文件类型编码");
        long material = repo.insert("INSERT INTO t_mch_applyment_material (applyment_id,file_type,media_type,size_bytes,payload_cipher,file_hash) VALUES (?,?,?,?,?,?)", id, fileType, mediaType, bytes.length, "", ApplymentCrypto.digest(Base64.getEncoder().encodeToString(bytes)));
        repo.jdbc().update("UPDATE t_mch_applyment_material SET payload_cipher=? WHERE id=?", crypto.encrypt(Base64.getEncoder().encodeToString(bytes), "material:" + material), material);
        JSONObject payload = new JSONObject(); payload.put("materialId", material);
        if("APPROVED".equals(row.getString("basicState"))) {
            enqueue(row, "MATERIAL", "material:" + material, payload);
            repo.jdbc().update("UPDATE t_mch_applyment_material SET state='QUEUED' WHERE id=?",material);
        }
        log(id, "UPLOAD", "上传私有材料 " + fileType, actor);
        JSONObject result = new JSONObject(); result.put("id", material); result.put("value", "material:" + material); return result;
    }
    public JSONObject readMaterial(long id, long material, ApplymentActor actor) {
        owned(id, actor, false);
        JSONObject row = repo.one("SELECT * FROM t_mch_applyment_material WHERE id=? AND applyment_id=?", material, id);
        if (row == null) throw new BizException("材料不存在或无权访问");
        log(id, "VIEW_MATERIAL", "预览私有材料 " + material, actor); return row;
    }
    private void reviewLog(long id,String decision,String reason,int submitted,Integer confirmed,ApplymentActor actor) {
        String summary="APPROVE".equals(decision)?"平台审核通过，已确认资料与费率":"平台审核驳回，请按原因补正";
        long record=repo.insert("INSERT INTO t_mch_applyment_log (applyment_id,event_type,summary,operator_sys_type,operator_id) VALUES (?,?,?,?,?)",id,"REVIEW_"+decision,summary,actor.sysType(),actor.userId());
        JSONObject data=new JSONObject();data.put("decision",decision);data.put("reason",reason);data.put("submittedRevision",submitted);data.put("confirmedRevision",confirmed);data.put("reviewerId",actor.userId());
        repo.jdbc().update("UPDATE t_mch_applyment_log SET details_cipher=? WHERE id=?",crypto.encrypt(data.toJSONString(),"reviewLog:"+record),record);
    }
    public void log(long id, String type, String summary, ApplymentActor actor) {
        repo.jdbc().update("INSERT INTO t_mch_applyment_log (applyment_id,event_type,summary,operator_sys_type,operator_id) VALUES (?,?,?,?,?)", id, type, summary, actor.sysType(), actor.userId());
    }
}
