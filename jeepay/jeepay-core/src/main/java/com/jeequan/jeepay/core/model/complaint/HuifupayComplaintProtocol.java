package com.jeequan.jeepay.core.model.complaint;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.exception.BizException;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** 对照斗拱三类客诉协议构造白名单请求，禁止浏览器覆盖商户、流水及接口地址。 */
public final class HuifupayComplaintProtocol {
    private HuifupayComplaintProtocol() {}
    public static final Set<String> SOURCES = Set.of("WECHAT","ALIPAY","HOTLINE_400");
    public static boolean mutation(String action) { return Set.of("REPLY","REFUND_FEEDBACK","COMPLETE").contains(action); }
    public static String path(String source,String action) {
        if (!SOURCES.contains(source)) throw new BizException("客诉来源无效");
        if ("SYNC".equals(action) || "QUERY".equals(action)) return switch(source) {
            case "WECHAT" -> "/v2/merchant/complaint/list/info/query";
            case "ALIPAY" -> "/v2/merchant/complaint/ali/list/info/query";
            default -> "/hotline/complaint/ticket/query";
        };
        if ("HOTLINE_400".equals(source) && "REPLY".equals(action)) return "/hotline/complaint/ticket/reply";
        if (!"WECHAT".equals(source)) throw new BizException("该来源未提供此渠道处理接口");
        return switch(action) {
            case "HISTORY" -> "/v2/merchant/complaint/history/query";
            case "PICTURE" -> "/v2/merchant/complaint/download/picture";
            case "REPLY" -> "/v2/merchant/complaint/reply";
            case "REFUND_FEEDBACK" -> "/v2/merchant/complaint/update/refundprogress";
            case "COMPLETE" -> "/v2/merchant/complaint/complete";
            default -> throw new BizException("不支持的客诉操作");
        };
    }
    public static JSONObject request(String source,String action,JSONObject row,JSONObject input) {
        path(source,action);
        JSONObject data = new JSONObject(true);
        boolean hotline = "HOTLINE_400".equals(source);
        if ("SYNC".equals(action) || "QUERY".equals(action)) {
            LocalDate begin=date(input.getString("beginDate")), end=date(input.getString("endDate"));
            if (end.isBefore(begin)) throw new BizException("结束日期不能早于开始日期");
            data.put("begin_date",hotline?begin.format(DateTimeFormatter.BASIC_ISO_DATE):begin.toString());
            data.put("end_date",hotline?end.format(DateTimeFormatter.BASIC_ISO_DATE):end.toString());
            data.put("huifu_id",required(row,"channelMchNo",64));
            int page = input.getIntValue("page");if(page<1)page=1;if(page>100000)throw new BizException("页码过大");
            if(hotline) {data.put("page_no",String.valueOf(page));data.put("page_size","50");}
            else {data.put("offset",String.valueOf((page-1)*50));data.put("limit","50");}
            String id="QUERY".equals(action)?required(row,"channelComplaintNo",64):text(input,"complaintNo",64,false);
            if(!id.isBlank())data.put(hotline?"ticket_id":"complaint_id",id);
            return data;
        }
        data.put(hotline?"ticket_id":"complaint_id",required(row,"channelComplaintNo",hotline?12:64));
        if(hotline) {
            data.put("remark",text(input,"content",3000,true));
            JSONArray urls=array(input,"urls");if(urls.size()>5)throw new BizException("最多五张图片");
            for(Object url:urls)if(!(url instanceof String s)||!https(s))throw new BizException("附件需为 HTTPS 图片地址");
            if(!urls.isEmpty())data.put("attachment_list",urls.toJSONString());return data;
        }
        if("PICTURE".equals(action)) {
            String url=text(input,"mediaUrl",256,true);
            if(!url.startsWith("https://api.mch.weixin.qq.com/v3/merchant-service/images/"))throw new BizException("只能下载该投诉的微信凭证");
            data.put("media_url",url);return data;
        }
        data.put("mch_id",required(row,"platformMchId",64));
        switch(action) {
            case "HISTORY" -> {int page=Math.max(1,input.getIntValue("page"));if(page>100000)throw new BizException("页码过大");data.put("offset",String.valueOf((page-1)*50));data.put("limit","50");}
            case "REPLY" -> {
                data.put("complainted_mchid",required(row,"subMchId",64));
                data.put("response_content",text(input,"content",200,true));
                files(data,input,"response_pic");
                String url=text(input,"jumpUrl",512,false), label=text(input,"jumpUrlText",20,false);
                if(!url.isBlank()){if(!https(url)||label.isBlank())throw new BizException("跳转链接需为 HTTPS 并填写文案");data.put("jump_url",url);data.put("jump_url_text",label);}
            }
            case "COMPLETE" -> data.put("complainted_mchid",required(row,"subMchId",64));
            case "REFUND_FEEDBACK" -> {
                String decision=text(input,"decision",16,true);if(!Set.of("APPROVE","REJECT").contains(decision))throw new BizException("审批动作无效");
                data.put("action",decision);
                if("APPROVE".equals(decision)){String days=text(input,"refundDays",4,true);if(!days.matches("[0-9]{1,4}"))throw new BizException("预计退款工作日须为非负整数");data.put("launch_refund_day",days);}
                else {data.put("reject_reason",text(input,"rejectReason",200,true));files(data,input,"reject_media_pic");}
                String remark=text(input,"content",200,false);if(!remark.isBlank())data.put("remark",remark);
            }
        }
        return data;
    }
    private static LocalDate date(String s){try{return LocalDate.parse(s);}catch(Exception e){throw new BizException("请选择开始、结束日期");}}
    public static String text(JSONObject value,String key,int max,boolean required){String s=value.getString(key);s=s==null?"":s.trim();if(s.length()>max||(required&&s.isBlank()))throw new BizException(key+" 为空或超出长度限制 "+max);return s;}
    public static String required(JSONObject row,String key,int max){return text(row,key,max,true);}
    /** 汇付无记录时可能返回 JSON null、空串或字符串 "null"，统一为空数组。 */
    public static JSONArray array(JSONObject obj,String key){
        Object value=obj.get(key);
        if(value==null)return new JSONArray();
        if(value instanceof JSONArray array)return array;
        if(value instanceof String text){
            text=text.trim();
            if(text.isEmpty()||"null".equals(text))return new JSONArray();
            try{Object parsed=JSON.parse(text);if(parsed instanceof JSONArray array)return array;}
            catch(JSONException ignored){ }
        }
        throw new BizException(key+" 格式错误，应为数组或空值");
    }
    public static boolean https(String value){try{var uri=java.net.URI.create(value);return "https".equalsIgnoreCase(uri.getScheme())&&uri.getHost()!=null&&uri.getUserInfo()==null&&value.length()<=2048;}catch(Exception e){return false;}}
    private static void files(JSONObject data,JSONObject input,String prefix){JSONArray ids=array(input,"fileIds");if(ids.size()>4)throw new BizException("最多四张举证图片");JSONObject files=new JSONObject();for(int i=0;i<ids.size();i++)files.put(prefix+(i+1),String.valueOf(ids.get(i)));if(!files.isEmpty())data.put("file_info",files.toJSONString());}
    public static JSONArray list(JSONObject response,String source){return array(response,"HOTLINE_400".equals(source)?"complaints":"complaint_list");}
    public static String state(String source,String value){
        if(value==null)return "UNKNOWN";
        return switch(source){
            case "WECHAT" -> switch(value){case "PENDING" -> "PENDING";case "PROCESSING" -> "PROCESSING";case "PROCESSED" -> "COMPLETED";default -> "UNKNOWN";};
            case "ALIPAY" -> switch(value){case "A-WAIT_PROCESS","A-OVERDUE" -> "PENDING";case "A-PROCESSED","A-OVERDUE_PROCESSED" -> "COMPLETED";case "A-DROP_COMPLAIN","A-DROP_OVERDUE_COMPLAIN","A-DROP_PROCESSED","A-DROP_OVERDUE_PROCESSED" -> "WITHDRAWN";default -> "UNKNOWN";};
            default -> switch(value){case "1","2","3" -> "PENDING";case "6" -> "PROCESSING";case "4" -> "COMPLETED";default -> "UNKNOWN";};
        };
    }
}
