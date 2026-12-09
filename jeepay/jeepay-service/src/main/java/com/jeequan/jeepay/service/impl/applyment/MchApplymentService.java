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
    private static final String PUBLIC_COLUMNS = "id,applyment_no,mch_no,app_id,isv_no,if_code,merchant_type,basic_state,busi_state,sign_state,config_state,cache_state,channel_mch_no,basic_apply_no,busi_apply_no,current_revision,version,last_error_code,created_at,updated_at";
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
    public JSONObject list(ApplymentActor actor, int page, String appId, String mchNo) {
        String scope = actor.manager() ? mchNo : actor.mchNo();
        List<Object> args = new ArrayList<>(); List<String> conditions = new ArrayList<>();
        if (scope != null && !scope.isBlank()) { conditions.add("mch_no=?"); args.add(scope); }
        if (appId != null && !appId.isBlank()) { conditions.add("app_id=?"); args.add(appId); }
        String where = conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);
        Long total = repo.jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment" + where, Long.class, args.toArray());
        args.add(Math.min(Math.max(page - 1, 0), 100000) * 20);
        JSONObject result = new JSONObject(); result.put("total", total);
        result.put("records", repo.rows("SELECT " + PUBLIC_COLUMNS + " FROM t_mch_applyment" + where + " ORDER BY id DESC LIMIT 20 OFFSET ?", args.toArray()));
        return result;
    }
    public List<JSONObject> apps(ApplymentActor actor, String search) {
        String sql = "SELECT a.app_id,a.app_name,a.mch_no,m.mch_name FROM t_mch_app a JOIN t_mch_info m ON m.mch_no=a.mch_no JOIN t_isv_info i ON i.isv_no=m.isv_no WHERE a.state=1 AND m.state=1 AND i.state=1 AND m.type=2";
        List<Object> args = new ArrayList<>();
        if (!actor.manager()) { sql += " AND a.mch_no=?"; args.add(actor.mchNo()); }
        if (search != null && !search.isBlank()) {
            sql += " AND (a.app_id LIKE ? OR a.app_name LIKE ? OR m.mch_no LIKE ?)";
            String like = "%" + search.substring(0, Math.min(search.length(), 64)) + "%";
            args.add(like); args.add(like); args.add(like);
        }
        return repo.rows(sql + " ORDER BY a.created_at DESC LIMIT 100", args.toArray());
    }
    public JSONObject detail(long id, ApplymentActor actor) {
        JSONObject row = owned(id, actor, false);
        JSONObject result = repo.one("SELECT " + PUBLIC_COLUMNS + " FROM t_mch_applyment WHERE id=?", id);
        result.put("logs", repo.rows("SELECT event_type,summary,operator_sys_type,created_at FROM t_mch_applyment_log WHERE applyment_id=? ORDER BY id DESC LIMIT 100", id));
        result.put("materials", repo.rows("SELECT id,file_type,media_type,size_bytes,state FROM t_mch_applyment_material WHERE applyment_id=? ORDER BY id", id));
        result.put("tasks", repo.rows("SELECT id,task_type,state,attempts,last_error_code,created_at FROM t_mch_applyment_task WHERE applyment_id=? ORDER BY id DESC LIMIT 20", id));
        if (row.getString("resultCipher") != null) {
            JSONObject trusted = JSON.parseObject(crypto.decrypt(row.getString("resultCipher"), "result:" + id));
            result.put("signLinks", trusted.getJSONArray("signLinks"));
            result.put("products", trusted.getJSONObject("products"));
            result.put("realNameStates", trusted.getJSONObject("realNameStates"));
            result.put("confirmLinks", trusted.getJSONArray("confirmLinks"));
        }
        result.put("blockingReasons", blockers(row));
        return result;
    }
    public List<String> blockers(JSONObject row) {
        List<String> items = new ArrayList<>();
        if (!"APPROVED".equals(row.getString("basicState"))) items.add("开户尚未审核通过");
        if (!"OPENED".equals(row.getString("busiState"))) items.add("支付业务开通结果尚未确认");
        if (!Set.of("SIGNED", "NOT_REQUIRED").contains(row.getString("signState"))) items.add("协议签署状态尚未确认");
        if (!"SUCCESS".equals(row.getString("configState"))) items.add("支付参数尚未同步");
        items.add("支付方式授权/终端备案及费率请在应用支付配置中核验，通道需显式启用");
        return items;
    }
    public JSONObject form(long id, ApplymentActor actor) {
        JSONObject row = owned(id, actor, false);
        JSONObject data = snapshot(row);
        if (!actor.manager()) {
            data.remove("business");
            for (String field : HuifupayApplymentSchema.OPERATOR_FIELDS) data.getJSONObject("basic").remove(field);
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
        if (!HuifupayApplymentSchema.VERSION.equals(request.getString("schemaVersion"))) throw new BizException("进件表单版本已更新，请刷新页面");
        String type = request.getString("merchantType");
        if (!Set.of("ENT", "INDV").contains(type == null ? "" : type)) throw new BizException("商户主体类型无效");
        JSONObject basic = HuifupayApplymentSchema.normalize(type, request.getJSONObject("basic"), false);
        if (!actor.manager() && basic.keySet().stream().anyMatch(HuifupayApplymentSchema.OPERATOR_FIELDS::contains))
            throw new BizException("结算费用及额外产品开通配置需由运营确认");
        JSONObject business = actor.manager() ? HuifupayApplymentSchema.normalize("BUSINESS", request.getJSONObject("business") == null ? new JSONObject() : request.getJSONObject("business"), false) : new JSONObject();
        JSONObject row;
        int revision = 1;
        if (id == null) {
            JSONObject app = identity(request.getString("appId"), actor);
            // 锁商户行，跨应用防重复开户；未知结果期间同样不释放活动锁。
            repo.one("SELECT mch_no FROM t_mch_info WHERE mch_no=? FOR UPDATE", app.getString("mchNo"));
            if (repo.one("SELECT id FROM t_mch_applyment WHERE mch_no=? AND isv_no=? AND if_code='huifupay' AND (active_slot=1 OR basic_state='APPROVED') LIMIT 1", app.getString("mchNo"), app.getString("isvNo")) != null)
                throw new BizException("该商户已有汇付进件或成功账户，请继续原申请，避免重复开户");
            JSONObject cfg = isvConfig(app);
            id = repo.insert("INSERT INTO t_mch_applyment (applyment_no,mch_no,app_id,isv_no,merchant_type,channel_env,created_uid,created_sys_type) VALUES (?,?,?,?,?,?,?,?)",
                    number("AP"), app.getString("mchNo"), app.getString("appId"), app.getString("isvNo"), type, environment(cfg), actor.userId(), actor.sysType());
            row = internal(id);
        } else {
            row = owned(id, actor, true); expectVersion(row, request); currentIdentity(row);
            if (!Objects.equals(row.getString("appId"), request.getString("appId")) || !Objects.equals(type, row.getString("merchantType"))) throw new BizException("提交后不能变更应用或主体类型");
            if (!Set.of("DRAFT", "REJECTED", "APPROVED").contains(row.getString("basicState")) || Set.of("QUEUED", "REVIEWING", "UNKNOWN", "OPENED").contains(row.getString("busiState")))
                throw new BizException("当前申请不可编辑，请先查询办理结果");
            JSONObject previous = snapshot(row);
            if (!actor.manager()) for (String field : HuifupayApplymentSchema.OPERATOR_FIELDS)
                if (previous.getJSONObject("basic").containsKey(field)) basic.put(field, previous.getJSONObject("basic").get(field));
            if ("APPROVED".equals(row.getString("basicState")) && !Objects.equals(previous.getJSONObject("basic"), basic)) throw new BizException("已通过的开户资料不能覆盖，请使用渠道资料变更流程");
            if (!actor.manager()) business = previous.getJSONObject("business");
            revision = row.getIntValue("currentRevision") + 1;
            repo.jdbc().update("UPDATE t_mch_applyment SET current_revision=?,version=version+1 WHERE id=?", revision, id);
        }
        JSONObject payload = new JSONObject(); payload.put("basic", basic); payload.put("business", business);
        payload.put("merchantType", type); payload.put("appId", row.getString("appId"));
        repo.jdbc().update("INSERT INTO t_mch_applyment_revision (applyment_id,revision_no,schema_version,payload_cipher,payload_hash) VALUES (?,?,?,?,?)",
                id, revision, HuifupayApplymentSchema.VERSION, crypto.encrypt(payload.toJSONString(), revisionContext(id, revision)), ApplymentCrypto.digest(payload.toJSONString()));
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
        JSONObject row = owned(id, actor, true); expectVersion(row, command); currentIdentity(row); isvConfig(row);
        if ("CLOSE".equals(action)) {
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
            notificationUrl(); // 本地配置问题在调度前返回，避免被误判为上游提交未知。
            boolean open = "OPEN".equals(action);
            if (open && !actor.manager()) throw new BizException("业务开通涉及渠道费用，请由运营确认后提交");
            if (open ? !"APPROVED".equals(row.getString("basicState")) || !Set.of("NOT_STARTED", "REJECTED").contains(row.getString("busiState")) : !Set.of("DRAFT", "REJECTED").contains(row.getString("basicState")))
                throw new BizException("当前状态不允许提交；已发出的申请应先查询原结果");
            JSONObject data = HuifupayApplymentSchema.normalize(open ? "BUSINESS" : row.getString("merchantType"), snapshot(row).getJSONObject(open ? "business" : "basic"), true);
            String dedup = action + ":" + id + ":" + row.getIntValue("currentRevision");
            if (repo.one("SELECT id FROM t_mch_applyment_task WHERE dedup_key=?", dedup) != null) {
                if (!open || !"REJECTED".equals(row.getString("busiState")))
                    throw new BizException("本版本已提交，请修改并保存新版本后再提交");
                // 明确失败的业务开通可重试同一资料；行锁和 version 阻止重复点击。
                dedup += ":retry:" + row.getLongValue("version");
            }
            resolveMaterials(id, data);
            if (open && row.getString("busiApplyNo") != null) data.put("_modify", true);
            enqueue(row, open ? "OPEN" : "SUBMIT", dedup, data);
            repo.jdbc().update("UPDATE t_mch_applyment_revision SET frozen_at=COALESCE(frozen_at,CURRENT_TIMESTAMP(3)) WHERE applyment_id=? AND revision_no=?", id, row.getIntValue("currentRevision"));
            repo.jdbc().update("UPDATE t_mch_applyment SET " + (open ? "busi_state" : "basic_state") + "='QUEUED'," + (open ? "busi_apply_no=NULL," : "basic_apply_no=NULL,") + "version=version+1,last_error_code=NULL WHERE id=?", id);
        } else throw new BizException("不支持的进件操作");
        log(id, action, "操作已受理", actor);
        return detail(id, actor);
    }
    @Transactional(rollbackFor = Exception.class)
    public long enqueue(JSONObject row, String type, String dedup, JSONObject data) {
        JSONObject existing = repo.one("SELECT id FROM t_mch_applyment_task WHERE dedup_key=?", dedup);
        if (existing != null) return existing.getLongValue("id");
        long task = repo.insert("INSERT INTO t_mch_applyment_task (applyment_id,revision_no,task_type,dedup_key,req_seq_id,req_date) VALUES (?,?,?,?,?,?)",
                row.getLongValue("id"), row.getIntValue("currentRevision"), type, dedup, number("AR"), LocalDate.now(ZoneId.of("Asia/Shanghai")).format(DateTimeFormatter.BASIC_ISO_DATE));
        repo.jdbc().update("UPDATE t_mch_applyment_task SET request_cipher=? WHERE id=?", crypto.encrypt(data.toJSONString(), "task:" + task), task);
        return task;
    }
    private void resolveMaterials(long id, JSONObject data) {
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
        if (material == null || !"SUCCESS".equals(material.getString("state"))) throw new BizException("材料尚未上传至汇付，请稍后查询");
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
            else if (value != null && (isMaterialField(key) || value.toString().startsWith("material:"))) object.put(key, materialReference(id, key, value.toString()));
        }
        else if (nested instanceof JSONArray list) for (Object item : list) resolveNestedMaterials(id, item);
    }
    @Transactional(rollbackFor = Exception.class)
    public JSONObject material(long id, String fileType, byte[] bytes, String mediaType, ApplymentActor actor) {
        JSONObject row = owned(id, actor, true); currentIdentity(row);
        if (repo.jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_material WHERE applyment_id=?", Long.class, id) >= 64)
            throw new BizException("本申请材料数量已达上限，请联系运营处理");
        if (!Set.of("DRAFT", "REJECTED", "APPROVED").contains(row.getString("basicState"))) throw new BizException("当前申请不允许上传资料");
        if (!fileType.matches("F[0-9]{2,4}") || bytes.length == 0 || bytes.length > 2 * 1024 * 1024 || !Set.of("image/jpeg", "image/png", "image/bmp").contains(mediaType))
            throw new BizException("仅支持 2MB 以内的 JPG/PNG/BMP 图片及有效文件类型编码");
        long material = repo.insert("INSERT INTO t_mch_applyment_material (applyment_id,file_type,media_type,size_bytes,payload_cipher,file_hash) VALUES (?,?,?,?,?,?)", id, fileType, mediaType, bytes.length, "", ApplymentCrypto.digest(Base64.getEncoder().encodeToString(bytes)));
        repo.jdbc().update("UPDATE t_mch_applyment_material SET payload_cipher=? WHERE id=?", crypto.encrypt(Base64.getEncoder().encodeToString(bytes), "material:" + material), material);
        JSONObject payload = new JSONObject(); payload.put("materialId", material);
        enqueue(row, "MATERIAL", "material:" + material, payload);
        log(id, "UPLOAD", "上传私有材料 " + fileType, actor);
        JSONObject result = new JSONObject(); result.put("id", material); result.put("value", "material:" + material); return result;
    }
    public JSONObject readMaterial(long id, long material, ApplymentActor actor) {
        owned(id, actor, false);
        JSONObject row = repo.one("SELECT * FROM t_mch_applyment_material WHERE id=? AND applyment_id=?", material, id);
        if (row == null) throw new BizException("材料不存在或无权访问");
        log(id, "VIEW_MATERIAL", "预览私有材料 " + material, actor); return row;
    }
    public void log(long id, String type, String summary, ApplymentActor actor) {
        repo.jdbc().update("INSERT INTO t_mch_applyment_log (applyment_id,event_type,summary,operator_sys_type,operator_id) VALUES (?,?,?,?,?)", id, type, summary, actor.sysType(), actor.userId());
    }
}
