package com.jeequan.jeepay.service.impl.applyment;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.exception.BizException;
import com.jeequan.jeepay.core.model.applyment.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.net.URI;
import java.util.*;

/** 仅持久化和编排独立实名；外部请求仍由支付进程执行。 */
@Service
public class ApplymentRealNameService {
    private final MchApplymentService service;
    public ApplymentRealNameService(MchApplymentService service) { this.service = service; }
    private static final Set<String> ACCEPTED = Set.of("00000000", "00000100", "90000000");
    private static final Set<String> RETRYABLE = Set.of("REJECTED", "FAILED", "CANCELED");

    private JSONObject source(JSONObject row) {
        for (JSONObject task : service.repository().rows("SELECT * FROM t_mch_applyment_task WHERE applyment_id=? AND task_type='OPEN' AND result_cipher IS NOT NULL ORDER BY id DESC LIMIT 30", row.getLongValue("id"))) {
            JSONObject result = JSON.parseObject(service.crypto().decrypt(task.getString("resultCipher"), "taskResult:" + task.getLongValue("id")));
            if (ACCEPTED.contains(result.getString("code") == null ? "" : result.getString("code"))) return task;
        }
        throw new BizException("尚无业务开通已受理的提交记录，请先查询业务开通结果");
    }
    private JSONObject request(JSONObject task) {
        return JSON.parseObject(service.crypto().decrypt(task.getString("requestCipher"), "task:" + task.getLongValue("id")));
    }
    private JSONObject ready(long id, ApplymentActor actor, boolean lock) {
        JSONObject row = service.owned(id, actor, lock); service.requireOriginal(row); service.currentIdentity(row); service.queryConfig(row);
        if (!"APPROVED".equals(row.getString("basicState")) || !"OPENED".equals(row.getString("busiState")) || row.getString("channelMchNo") == null)
            throw new BizException("请先查询并确认开户及支付业务开通成功，再办理实名认证");
        return row;
    }
    @Transactional(rollbackFor = Exception.class)
    public JSONObject load(long id, ApplymentActor actor) {
        JSONObject row = ready(id, actor, true), source = source(row), sent = request(source);
        for (String channel : List.of("WX", "ALI")) {
            String key = "WX".equals(channel) ? "wx_conf_list" : "ali_conf_list";
            if (!sent.containsKey(key)) continue;
            JSONArray configs = JSON.parseArray(sent.getString(key));
            for (Object value : configs) {
                JSONObject cfg = (JSONObject) value;
                String sub = cfg.getString("pay_channel_id"); if (sub == null) sub = "";
                String scene = cfg.getString("pay_scene"); if (scene == null || scene.isBlank()) throw new BizException("原业务开通记录缺少支付场景");
                scene = realNameScene(channel, scene);
                String auto = "Y".equals(cfg.getString("is_check_real_name")) ? "Y" : "N";
                JSONObject existing = service.repository().one("SELECT * FROM t_mch_applyment_realname WHERE applyment_id=? AND channel=? AND pay_channel_id=? AND pay_scene=?", id, channel, sub, scene);
                if (existing == null) {
                    service.repository().jdbc().update("INSERT INTO t_mch_applyment_realname (applyment_id,channel,pay_channel_id,pay_scene,source_task_id,auto_apply,state) VALUES (?,?,?,?,?,?,?)",
                            id, channel, sub, scene, source.getLongValue("id"), auto, "Y".equals(auto) ? "AUTO_PENDING" : "NOT_CHECKED");
                } else if (existing.getLongValue("sourceTaskId") != source.getLongValue("id") || ("Y".equals(auto) && "N".equals(existing.getString("autoApply")))) {
                    String state = existing.getString("state");
                    if ("Y".equals(auto) && "NOT_APPLIED".equals(state)) state = "AUTO_PENDING";
                    service.repository().jdbc().update("UPDATE t_mch_applyment_realname SET source_task_id=?,auto_apply=?,state=?,version=version+1 WHERE id=?",
                            source.getLongValue("id"), auto, state, existing.getLongValue("id"));
                } else if ("NOT_APPLIED".equals(existing.getString("state")) && existing.getString("resultCipher") == null) {
                    service.repository().jdbc().update("UPDATE t_mch_applyment_realname SET state='NOT_CHECKED',version=version+1 WHERE id=?",existing.getLongValue("id"));
                }
            }
        }
        JSONObject result = new JSONObject(); result.put("records", records(row, source.getLongValue("id")));
        JSONObject frozen=service.schema(row.getString("ifCode"),row.getLongValue("id"),new ApplymentActor("MGR",0L,null));
        JSONObject schema=frozen.getJSONObject("REALNAME");
        if(schema==null){schema=new JSONObject();schema.put("WX",HuifupayRealNameSchema.legacyFields("WX"));schema.put("ALI",HuifupayRealNameSchema.legacyFields("ALI"));}
        result.put("schema",schema);
        return result;
    }
    private JSONObject record(long id, long rid, ApplymentActor actor, boolean lock) {
        ready(id, actor, lock);
        JSONObject r = service.repository().one("SELECT * FROM t_mch_applyment_realname WHERE id=? AND applyment_id=?" + (lock ? " FOR UPDATE" : ""), rid, id);
        if (r == null) throw new BizException("实名记录不存在或无权访问");
        if (r.getLongValue("sourceTaskId") != source(service.internal(id)).getLongValue("id")) throw new BizException("业务配置已变化，请刷新实名认证渠道");
        return r;
    }
    public static String realNameScene(String channel, String source) {
        if (!"WX".equals(channel)) return source;
        return switch (source) {
            case "1", "2", "3" -> "02";
            case "4", "5", "12", "13" -> "01";
            case "7" -> "07";
            case "8" -> "08";
            case "9" -> "09";
            case "10" -> "03";
            case "11" -> "05";
            default -> source;
        };
    }
    public static boolean supported(JSONObject r) {
        return "ALI".equals(r.getString("channel")) ? "1".equals(r.getString("payScene"))
                : Set.of("01","02","03","04","05","06","07","08","09").contains(r.getString("payScene"));
    }
    public static boolean canApply(JSONObject r) {
        if (!supported(r) || r.get("pendingTaskId") != null || Set.of("1", "AUTHORIZED").contains(Objects.toString(r.get("authorizeState"), ""))) return false;
        return RETRYABLE.contains(r.getString("state")) || ("N".equals(r.getString("autoApply")) && "NOT_APPLIED".equals(r.getString("state")));
    }
    private List<JSONObject> records(JSONObject row, long source) {
        List<JSONObject> records = service.repository().rows("SELECT id,channel,pay_channel_id,pay_scene,source_task_id,auto_apply,state,authorize_state,channel_applyment_id,pending_task_id,pending_action,last_error_code,version,created_at,updated_at FROM t_mch_applyment_realname WHERE applyment_id=? AND source_task_id=? ORDER BY channel,pay_channel_id,pay_scene", row.getLongValue("id"), source);
        for (JSONObject r : records) {
            JSONObject stored = service.repository().one("SELECT result_cipher FROM t_mch_applyment_realname WHERE id=?", r.getLongValue("id"));
            if (stored.getString("resultCipher") != null) r.put("result", JSON.parseObject(service.crypto().decrypt(stored.getString("resultCipher"), "realnameResult:" + r.getLongValue("id"))));
            r.put("canApply", canApply(r)); r.put("supported", supported(r));
            r.put("history", service.repository().rows("SELECT id,task_type,state,attempts,last_error_code,req_seq_id,created_at FROM t_mch_applyment_task WHERE applyment_id=? AND dedup_key LIKE ? ORDER BY id DESC LIMIT 10", row.getLongValue("id"), "realname:" + r.getLongValue("id") + ":%"));
        }
        return records;
    }
    public JSONObject form(long id, long rid, ApplymentActor actor) {
        JSONObject r = record(id, rid, actor, false);
        JSONObject stored = service.repository().one("SELECT payload_cipher FROM t_mch_applyment_realname WHERE id=?", rid);
        service.log(id, "REALNAME_VIEW", "查看实名认证资料", actor);
        if (stored.getString("payloadCipher") != null) return JSON.parseObject(service.crypto().decrypt(stored.getString("payloadCipher"), "realnamePayload:" + rid));
        JSONObject row = service.internal(id), basic = service.snapshot(row).getJSONObject("basic"), defaults = new JSONObject();
        if ("WX".equals(r.getString("channel"))) {
            defaults.put("name", basic.getString("reg_name")); defaults.put("mobile", basic.getString("contact_mobile_no")); defaults.put("id_card_number", basic.getString("legal_cert_no")); defaults.put("contact_type", "LEGAL");
            for (String[] names : List.of(new String[]{"legal_cert_front_pic","identification_front_copy"}, new String[]{"legal_cert_back_pic","identification_back_copy"}, new String[]{"store_header_pic","store_header_copy"}, new String[]{"store_indoor_pic","store_indoor_copy"}, new String[]{"detail_addr","store_address"}, new String[]{"area_id","store_address_code"}))
                if (basic.containsKey(names[0])) defaults.put(names[1], basic.get(names[0]));
        } else {
            JSONObject contact = new JSONObject(); contact.put("name", basic.getString("reg_name")); contact.put("mobile", basic.getString("contact_mobile_no")); contact.put("id_card_number", basic.getString("legal_cert_no")); defaults.put("contact_person_info", contact.toJSONString());
        }
        return defaults;
    }
    @Transactional(rollbackFor = Exception.class)
    public JSONObject command(long id, long rid, boolean apply, JSONObject command, ApplymentActor actor) {
        JSONObject row = ready(id, actor, true), r = record(id, rid, actor, true);
        if (command.getLongValue("version") != r.getLongValue("version")) throw new BizException("实名记录已更新，请刷新后操作");
        if (!supported(r)) throw new BizException("该业务场景未能按官方文档映射到独立实名接口，请向渠道核实办理方式");
        if (r.get("pendingTaskId") != null) throw new BizException("实名任务正在处理，请勿重复操作");
        if (apply && !canApply(r)) throw new BizException("当前不允许重复提交实名；业务开通已选择自动实名时请先查询，失败或驳回后才可重提");
        JSONObject parameters = new JSONObject();
        if (apply) {
            service.isvConfig(row);
            JSONObject original = command.getJSONObject("parameters");
            parameters = HuifupayRealNameSchema.normalize(r.getString("channel"), original, ref -> service.realNameMaterial(id, ref));
            service.repository().jdbc().update("UPDATE t_mch_applyment_realname SET payload_cipher=? WHERE id=?", service.crypto().encrypt(original.toJSONString(), "realnamePayload:" + rid), rid);
        }
        JSONObject payload = new JSONObject(); payload.put("realNameId", rid); payload.put("parameters", parameters);
        long task = service.enqueue(row, apply ? "REALNAME_APPLY" : "REALNAME_QUERY", "realname:" + rid + ":" + r.getLongValue("version"), payload);
        service.repository().jdbc().update("UPDATE t_mch_applyment_realname SET pending_task_id=?,pending_action=?,state=?,version=version+1,last_error_code=NULL WHERE id=?", task, apply ? "APPLY" : "QUERY", apply ? "SUBMITTING" : r.getString("state"), rid);
        service.log(id, apply ? "REALNAME_APPLY" : "REALNAME_QUERY", (apply ? "提交" : "查询") + ("WX".equals(r.getString("channel")) ? "微信" : "支付宝") + "实名认证任务已创建", actor);
        return load(id, actor);
    }
    public JSONObject context(JSONObject task) {
        JSONObject payload = request(task), r = service.repository().one("SELECT * FROM t_mch_applyment_realname WHERE id=? AND applyment_id=?", payload.getLongValue("realNameId"), task.getLongValue("applymentId"));
        if (r == null || r.getLongValue("pendingTaskId") != task.getLongValue("id")) throw new BizException("实名任务已被替换");
        JSONObject row = service.internal(task.getLongValue("applymentId")); service.queryConfig(row);
        if (!"OPENED".equals(row.getString("busiState")) || source(row).getLongValue("id") != r.getLongValue("sourceTaskId")) throw new BizException("原业务配置已变化，请重新核验实名任务");
        JSONObject data = payload.getJSONObject("parameters"); if (data == null) data = new JSONObject();
        data.put("req_seq_id", task.getString("reqSeqId")); data.put("req_date", task.getString("reqDate")); data.put("huifu_id", row.getString("channelMchNo")); data.put("pay_scene", r.getString("payScene"));
        if (!r.getString("payChannelId").isBlank()) data.put("pay_channel_id", r.getString("payChannelId"));
        JSONObject result = new JSONObject(); result.put("record", r); result.put("data", data); result.put("config", service.queryConfig(row)); return result;
    }
    @Transactional(rollbackFor = Exception.class)
    public void complete(JSONObject task, JSONObject response) {
        JSONObject payload = request(task); long rid = payload.getLongValue("realNameId");
        JSONObject r = service.repository().one("SELECT * FROM t_mch_applyment_realname WHERE id=? AND applyment_id=? FOR UPDATE", rid, task.getLongValue("applymentId"));
        if (r == null || r.getLongValue("pendingTaskId") != task.getLongValue("id")) return;
        JSONObject row = service.internal(task.getLongValue("applymentId"));
        JSONObject config = service.queryConfig(row);
        if (!"OPENED".equals(row.getString("busiState")) || source(row).getLongValue("id") != r.getLongValue("sourceTaskId")) throw new SecurityException("实名结果对应的原业务配置已变化");
        if ((response.getString("huifu_id") != null && !Objects.equals(row.getString("channelMchNo"), response.getString("huifu_id")))
                || (!r.getString("payChannelId").isBlank() && response.getString("pay_channel_id") != null && !r.getString("payChannelId").equals(response.getString("pay_channel_id")))
                || (response.getString("pay_scene") != null && !r.getString("payScene").equals(response.getString("pay_scene")))
                || (response.getString("product_id") != null && !config.getString("productId").equals(response.getString("product_id")))
                || (response.getString("sys_id") != null && !config.getString("sysId").equals(response.getString("sys_id")))) throw new SecurityException("实名响应归属不匹配");
        String code = response.getString("resp_code");
        if (code == null || !code.matches("\\d{8}")) throw new SecurityException("实名响应业务码无效");
        boolean apply = "REALNAME_APPLY".equals(task.getString("taskType")), success = "00000000".equals(code);
        JSONObject detail = new JSONObject(); detail.put("code", code); detail.put("description", response.getString("resp_desc"));
        String state = r.getString("state"), auth = r.getString("authorizeState"), external = r.getString("channelApplymentId");
        if (apply) {
            if (ACCEPTED.contains(code)) {
                state = "SUBMITTED"; if (response.getString("applyment_id") != null) external = response.getString("applyment_id");
            } else state = Set.of("99999999", "00000002", "00000003", "00000004", "00000005", "00000102", "00000113").contains(code) ? "UNKNOWN" : "FAILED";
        } else if (success) {
            String raw = response.getString("WX".equals(r.getString("channel")) ? "applyment_stat" : "order_status");
            state = state(raw); auth = response.getString("authorize_stat");
            String candidate = response.getString("WX".equals(r.getString("channel")) ? "applyment_id" : "order_no"); if (candidate != null) external = candidate;
            detail.put("rawState", raw); detail.put("rejectReason", response.get("reject_reason")); detail.put("rejectFields", response.getString("reject_param"));
            detail.put("smid", response.getString("smid"));
            Object authorization = response.get("check_result_list");
            if (authorization instanceof String text && !text.isBlank()) {
                try { authorization = JSON.parseArray(text); } catch (Exception ignored) { authorization = null; }
            }
            if (authorization instanceof JSONArray) detail.put("authorizationResults", authorization);
            if ("WX".equals(r.getString("channel"))) detail.put("qrImage", wxImage(response.getString("qrcode_data")));
            else detail.put("qrUrl", aliUrl(response.getString("qrcode")));
        }
        service.repository().jdbc().update("UPDATE t_mch_applyment_realname SET state=?,authorize_state=?,channel_applyment_id=?,result_cipher=?,pending_task_id=NULL,pending_action=NULL,last_error_code=?,version=version+1 WHERE id=?", state, auth, external, service.crypto().encrypt(detail.toJSONString(), "realnameResult:" + rid), success || (apply && ACCEPTED.contains(code)) ? null : code, rid);
        service.repository().jdbc().update("UPDATE t_mch_applyment_task SET result_cipher=?,state=?,last_error_code=?,lease_until=NULL WHERE id=?", service.crypto().encrypt(detail.toJSONString(), "taskResult:" + task.getLongValue("id")), success || (apply && ACCEPTED.contains(code)) ? "SUCCESS" : "UNKNOWN".equals(state) ? "UNKNOWN" : "FAILED", success ? null : code, task.getLongValue("id"));
        service.log(row.getLongValue("id"), "REALNAME_RESULT", "独立实名认证响应已验签并记录", new ApplymentActor("SYSTEM", 0L, row.getString("mchNo")));
    }
    @Transactional(rollbackFor = Exception.class)
    public void failed(JSONObject task, String code) {
        JSONObject payload = request(task);
        service.repository().jdbc().update("UPDATE t_mch_applyment_realname SET state=CASE WHEN pending_action='APPLY' THEN 'UNKNOWN' ELSE state END,pending_task_id=NULL,pending_action=NULL,last_error_code=?,version=version+1 WHERE id=? AND applyment_id=? AND pending_task_id=?", code, payload.getLongValue("realNameId"), task.getLongValue("applymentId"), task.getLongValue("id"));
    }
    public static String state(String raw) {
        return switch (raw == null ? "" : raw) {
            case "APPLYMENT_STATE_NOAPPLY", "NOT_APPLY" -> "NOT_APPLIED";
            case "APPLYMENT_STATE_EDITTING" -> "EDITING";
            case "APPLYMENT_STATE_WAITTING_FOR_AUDIT", "AUDITING" -> "AUDITING";
            case "APPLYMENT_STATE_WAITTING_FOR_CONFIRM_CONTACT", "CONTACT_CONFIRM" -> "CONTACT_CONFIRM";
            case "APPLYMENT_STATE_WAITTING_FOR_CONFIRM_LEGALPERSON", "LEGAL_CONFIRM" -> "LEGAL_CONFIRM";
            case "APPLYMENT_STATE_PASSED", "AUDIT_PASS" -> "PASSED";
            case "APPLYMENT_STATE_REJECTED", "AUDIT_REJECT" -> "REJECTED";
            case "APPLYMENT_STATE_FREEZED", "AUDIT_FREEZE" -> "FROZEN";
            case "APPLYMENT_STATE_CANCELED", "CANCELED" -> "CANCELED";
            default -> "UNKNOWN";
        };
    }
    public static String wxImage(String raw) {
        if (raw == null || raw.length() > 700000) return null;
        String base64 = raw;
        if (raw.startsWith("data:")) {
            int comma = raw.indexOf(',');
            if (comma < 0 || !Set.of("data:image/png;base64", "data:image/jpeg;base64", "data:image/jpg;base64").contains(raw.substring(0,comma))) return null;
            base64 = raw.substring(comma+1);
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(base64.replaceAll("\\s", ""));
            if (bytes.length < 24) return null;
            boolean png = HexFormat.of().formatHex(Arrays.copyOf(bytes,8)).equals("89504e470d0a1a0a");
            boolean jpeg = (bytes[0]&255)==255 && (bytes[1]&255)==216 && (bytes[2]&255)==255;
            if (!png && !jpeg) return null;
            try (var stream = javax.imageio.ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(bytes))) {
                var readers = javax.imageio.ImageIO.getImageReaders(stream);
                if (!readers.hasNext()) return null;
                var reader = readers.next();
                try {
                    reader.setInput(stream,true,true);
                    int width=reader.getWidth(0),height=reader.getHeight(0);
                    if(width<=0||height<=0||width>2048||height>2048||reader.read(0)==null)return null;
                } finally {reader.dispose();}
            }
            return "data:image/"+(png?"png":"jpeg")+";base64,"+Base64.getEncoder().encodeToString(bytes);
        } catch (Exception e) { return null; }
    }
    public static String aliUrl(String raw) {
        try { URI uri = URI.create(raw); String host = uri.getHost();
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getUserInfo() == null && host != null && (host.equals("alipay.com") || host.endsWith(".alipay.com")) && (uri.getPort() == -1 || uri.getPort() == 443) ? uri.toString() : null;
        } catch (Exception e) { return null; }
    }
}
