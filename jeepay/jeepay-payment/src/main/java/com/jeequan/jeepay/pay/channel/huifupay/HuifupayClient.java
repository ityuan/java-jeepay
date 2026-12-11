package com.jeequan.jeepay.pay.channel.huifupay;

import com.alibaba.fastjson.JSONObject;
import com.jeequan.jeepay.core.model.params.huifupay.HuifupayIsvParams;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/** 每次请求独立使用当前服务商的密钥，避免 SDK 全局静态配置串户。 */
@Component
@Slf4j
public class HuifupayClient {
    public static final String HOSTING_PREORDER = "/v2/trade/hosting/payment/preorder";
    public static final String HOSTING_QUERY = "/v2/trade/hosting/payment/queryorderinfo";
    public static final String HOSTING_CLOSE = "/v2/trade/hosting/payment/close";
    public static final String HOSTING_REFUND = "/v2/trade/hosting/payment/htRefund";
    public static final String HOSTING_REFUND_QUERY = "/v2/trade/hosting/payment/queryRefundInfo";
    public static final String JSPAY = "/v3/trade/payment/jspay";
    public static final String MICROPAY = "/v3/trade/payment/micropay";
    public static final String QUERY = "/v3/trade/payment/scanpay/query";
    public static final String CLOSE = "/v2/trade/payment/scanpay/close";
    public static final String REFUND = "/v3/trade/payment/scanpay/refund";
    public static final String REFUND_QUERY = "/v3/trade/payment/scanpay/refundquery";
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER).build();

    public JSONObject post(HuifupayIsvParams config, String path, JSONObject data) throws Exception {
        URI base = base(config);
        if (java.util.Set.of("/v2/merchant/busi/open", "/v2/merchant/busi/modify").contains(path)) {
            data = com.jeequan.jeepay.core.model.applyment.HuifupayApplymentSchema.businessRequest(data);
            data.put("union_conf_list", com.jeequan.jeepay.core.model.applyment.HuifupayMerchantBusiness.unionConfiguration(
                    (JSONObject) JSONObject.toJSON(config)));
        }
        JSONObject envelope = new JSONObject();
        envelope.put("sys_id", config.getSysId());
        envelope.put("product_id", config.getProductId());
        envelope.put("data", data);
        envelope.put("sign", HuifupaySignUtils.sign(data.toJSONString(), config.getPrivateKey()));
        String json = envelope.toJSONString();
        if (java.util.Set.of("/v2/merchant/basicdata/ent", "/v2/merchant/basicdata/indv",
                "/v2/merchant/basicdata/modify", "/v2/merchant/busi/open", "/v2/merchant/busi/modify").contains(path)) {
            log.info("Huifu applyment request path={} parameters={}", path, json);
        }
        return verified(config, send(base.resolve(path), json));
    }

    private URI base(HuifupayIsvParams config) {
        String host = StringUtils.defaultIfBlank(config.getGatewayUrl(), "https://api.huifu.com");
        URI base = URI.create(host);
        if (!"https".equalsIgnoreCase(base.getScheme()) || base.getHost() == null
                || base.getRawQuery() != null || base.getRawFragment() != null || base.getUserInfo() != null
                || !(base.getPath().isEmpty() || "/".equals(base.getPath()))) {
            throw new IllegalArgumentException("斗拱网关必须为不含路径、查询参数的 HTTPS 地址");
        }
        return base;
    }

    /** 进件图片必须使用 multipart；不接受由浏览器指定的远程下载 URL。 */
    public JSONObject picture(HuifupayIsvParams config, JSONObject data, byte[] bytes, String mediaType) throws Exception {
        String boundary = "Jeepay" + java.util.UUID.randomUUID().toString().replace("-", "");
        var out = new java.io.ByteArrayOutputStream();
        JSONObject fields = new JSONObject(); fields.put("sys_id", config.getSysId()); fields.put("product_id", config.getProductId());
        fields.put("data", data.toJSONString()); // 图片接口按官方契约不加签。
        for (String key : fields.keySet()) {
            out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + key + "\"\r\n\r\n" + fields.getString(key) + "\r\n").getBytes(StandardCharsets.UTF_8));
        }
        String ext = "image/png".equals(mediaType) ? "png" : "image/bmp".equals(mediaType) ? "bmp" : "jpg";
        out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"material." + ext + "\"\r\nContent-Type: " + mediaType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(bytes); out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        JSONObject envelope = parseEnvelope(sendMultipart(base(config).resolve("/v2/supplementary/picture"), boundary, out.toByteArray()));
        JSONObject body = responseBody(envelope);
        String optionalSign = envelope.getString("sign");
        if (optionalSign != null && !optionalSign.isBlank() && !HuifupaySignUtils.verifyResponse(body.toJSONString(), optionalSign, config.getHuifuPublicKey()))
            throw new HuifupayResponseException(HuifupayResponseException.Reason.BAD_SIGNATURE, envelope);
        // 只有图片接口按 HTTPS + 响应结构及业务码确认，不把此例外用于交易或开户。
        String code = body.getString("resp_code");
        if (code == null || !code.matches("[0-9]{8}")) throw new HuifupayResponseException(HuifupayResponseException.Reason.INVALID_CODE, envelope);
        if (!"00000000".equals(code)) throw new HuifupayResponseException(HuifupayResponseException.Reason.CHANNEL_REJECTED, envelope);
        String fileId = body.getString("file_id");
        if (fileId == null || fileId.isBlank() || fileId.length() > 128 || fileId.chars().anyMatch(Character::isISOControl))
            throw new HuifupayResponseException(HuifupayResponseException.Reason.MISSING_FILE_ID, envelope);
        for (String key : new String[]{"req_seq_id", "req_date"})
            if (body.containsKey(key) && !java.util.Objects.equals(body.getString(key), data.getString(key)))
                throw new HuifupayResponseException(HuifupayResponseException.Reason.CONTEXT_MISMATCH, envelope);
        return body;
    }

    private JSONObject parseEnvelope(String raw) {
        try {
            JSONObject response = JSONObject.parseObject(raw);
            if (response != null) return response;
        } catch (Exception ignored) { }
        throw new HuifupayResponseException(HuifupayResponseException.Reason.INVALID_JSON, null);
    }
    private JSONObject responseBody(JSONObject envelope) {
        try {
            JSONObject body = envelope.getJSONObject("data");
            if (body != null) return body;
        } catch (Exception ignored) { }
        throw new HuifupayResponseException(HuifupayResponseException.Reason.MISSING_DATA, envelope);
    }
    private JSONObject verified(HuifupayIsvParams config, String raw) {
        JSONObject response = parseEnvelope(raw);
        JSONObject body = responseBody(response);
        String sign = response.getString("sign");
        if (sign == null || sign.isBlank()) throw new HuifupayResponseException(HuifupayResponseException.Reason.MISSING_SIGNATURE, response);
        if (!HuifupaySignUtils.verifyResponse(body.toJSONString(), sign, config.getHuifuPublicKey()))
            throw new HuifupayResponseException(HuifupayResponseException.Reason.BAD_SIGNATURE, response);
        return body;
    }

    protected String sendMultipart(URI uri, String boundary, byte[] bytes) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(bytes)).build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) throw new HuifupayHttpException(response.statusCode());
        return response.body();
    }

    protected String send(URI uri, String json) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8)).build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) throw new HuifupayHttpException(response.statusCode());
        return response.body();
    }
}
