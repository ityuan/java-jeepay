package com.jeequan.jeepay.pay.complaint;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.exception.BizException;
import com.jeequan.jeepay.core.model.complaint.*;
import com.jeequan.jeepay.service.impl.complaint.*;
import com.jeequan.jeepay.service.impl.applyment.ApplymentCrypto;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static com.jeequan.jeepay.core.model.complaint.HuifupayComplaintProtocol.*;

/** 内存库真实事务；不调用生产渠道，不产生真实回复或退款。 */
@SpringJUnitConfig(ComplaintIntegrationTest.Config.class)
class ComplaintIntegrationTest {
    @Configuration @EnableTransactionManagement(proxyTargetClass=true)
    static class Config {
        @Bean javax.sql.DataSource ds(){var d=new JdbcDataSource();d.setURL("jdbc:h2:mem:complaint;MODE=MySQL;DB_CLOSE_DELAY=-1");return d;}
        @Bean JdbcTemplate jdbc(javax.sql.DataSource ds){return new JdbcTemplate(ds);}
        @Bean PlatformTransactionManager tx(javax.sql.DataSource ds){return new DataSourceTransactionManager(ds);}
        @Bean ComplaintRepository repo(JdbcTemplate j){return new ComplaintRepository(j);}
        @Bean ApplymentCrypto crypto(){return new ApplymentCrypto();}
        @Bean ComplaintService service(ComplaintRepository r,ApplymentCrypto c){return new ComplaintService(r,c);}
        @Bean ComplaintResultService results(ComplaintService s){return new ComplaintResultService(s);}
    }
    @Autowired ComplaintService service;
    @Autowired ComplaintResultService results;
    final ComplaintActor merchant=new ComplaintActor("MCH",1L,"M1"),other=new ComplaintActor("MCH",2L,"M2"),manager=new ComplaintActor("MGR",9L,null);
    JdbcTemplate db;
    @BeforeEach void database()throws Exception{
        db=service.repository().jdbc();db.execute("DROP ALL OBJECTS");
        db.execute("CREATE TABLE t_mch_info(mch_no VARCHAR(64) PRIMARY KEY,mch_name VARCHAR(64),isv_no VARCHAR(64),state INT)");
        db.execute("CREATE TABLE t_mch_app(app_id VARCHAR(64) PRIMARY KEY,mch_no VARCHAR(64),state INT)");
        db.execute("CREATE TABLE t_pay_interface_define(if_code VARCHAR(20) PRIMARY KEY,state INT,is_support_complaint INT)");
        db.execute("CREATE TABLE t_pay_interface_config(id BIGINT AUTO_INCREMENT PRIMARY KEY,info_type INT,info_id VARCHAR(64),if_code VARCHAR(20),if_params VARCHAR(4096),state INT)");
        db.execute("CREATE TABLE t_pay_order(pay_order_id VARCHAR(64) PRIMARY KEY,app_id VARCHAR(64),mch_no VARCHAR(64),isv_no VARCHAR(64),if_code VARCHAR(20),channel_order_no VARCHAR(64),mch_order_no VARCHAR(64),amount BIGINT,state INT)");
        db.execute("CREATE TABLE t_sys_user(sys_user_id BIGINT,sys_type VARCHAR(8),realname VARCHAR(64),state INT)");
        com.jeequan.jeepay.pay.support.InitSqlTestSupport.create(db,"t_complaint","t_complaint_order","t_complaint_record","t_complaint_attachment","t_complaint_task");
        db.update("INSERT INTO t_mch_info VALUES ('M1','商户一','I1',1),('M2','商户二','I1',1)");
        db.update("INSERT INTO t_mch_app VALUES ('APP1','M1',1),('APP2','M1',1),('OTHER','M2',1)");
        db.update("INSERT INTO t_pay_interface_define VALUES ('huifupay',1,1)");
        db.update("INSERT INTO t_pay_interface_config(info_type,info_id,if_code,if_params,state) VALUES (1,'I1','huifupay',?,1)","{\"sysId\":\"S1\",\"productId\":\"P1\",\"privateKey\":\"test-only\",\"huifuPublicKey\":\"test-only\"}");
        for(String a:List.of("APP1","APP2"))db.update("INSERT INTO t_pay_interface_config(info_type,info_id,if_code,if_params,state) VALUES (3,?,'huifupay',?,1)",a,"{\"huifuId\":\"H1\"}");
        db.update("INSERT INTO t_pay_interface_config(info_type,info_id,if_code,if_params,state) VALUES (3,'OTHER','huifupay',?,1)","{\"huifuId\":\"H2\"}");
    }
    JSONObject input(String source){JSONObject p=new JSONObject();p.put("appId","APP1");p.put("sourceType",source);p.put("beginDate","2026-12-01");p.put("endDate","2026-12-09");p.put("requestKey",ComplaintService.number());return p;}
    JSONObject claim(JSONObject queued){long id=queued.getLongValue("id");db.update("UPDATE t_complaint_task SET state='RUNNING',lease_owner='owner' WHERE id=?",id);return service.repository().one("SELECT * FROM t_complaint_task WHERE id=?",id);}
    JSONObject success(){return JSON.parseObject("{\"resp_code\":\"00000000\",\"trans_stat\":\"S\"}");}
    JSONObject raw(String source,String no){JSONObject r=JSON.parseObject("{\"complaint_id\":\"C1\",\"huifu_id\":\"H1\",\"complaint_state\":\"PENDING\",\"complainted_mchid\":\"SUB1\",\"mchid\":\"WX1\",\"complaint_detail\":\"未收到商品\"}");if(source.equals("HOTLINE_400")){r.put("ticket_id",no);r.put("merchant_no","H1");r.put("event","1");}else r.put("complaint_id",no);return r;}
    JSONObject seed(String source){JSONObject t=claim(service.sync(input(source),merchant)),r=success();r.put(source.equals("HOTLINE_400")?"complaints":"complaint_list",new JSONArray(List.of(raw(source,"C1"))));results.complete(t,"owner",r);return service.repository().one("SELECT * FROM t_complaint");}
    JSONObject reply(){var p=new JSONObject();p.put("requestKey",ComplaintService.number());p.put("content","已联系消费者核实处理");return p;}
    @Test void isolatesEveryReadAndCommandByMerchant(){
        long id=seed("WECHAT").getLongValue("id");
        assertThrows(BizException.class,()->service.detail(id,other));
        assertThrows(BizException.class,()->service.command(id,"REPLY",reply(),other));
        var filters=new JSONObject();filters.put("mchNo","M1");assertEquals(0,service.list(other,filters).getLongValue("total"));
        var p=input("WECHAT");p.put("appId","APP1");assertThrows(BizException.class,()->service.sync(p,other));
        assertEquals(1,service.list(manager,new JSONObject()).getLongValue("total"));
    }
    @Test void protocolKeepsMerchantIdentifiersAndAllFormatsServerControlled(){
        var row=service.account("APP1",merchant);var p=input("HOTLINE_400");p.put("huifu_id","ATTACKER");p.put("page",2);
        var h=request("HOTLINE_400","SYNC",row,p);assertEquals("H1",h.getString("huifu_id"));assertEquals("20261201",h.getString("begin_date"));assertEquals("2",h.getString("page_no"));
        var w=request("WECHAT","SYNC",row,p);assertEquals("2026-12-01",w.getString("begin_date"));assertEquals("50",w.getString("offset"));
        assertThrows(BizException.class,()->path("ALIPAY","REPLY"));
    }
    @Test void sameAccountAcrossAppsDeduplicatesAndDoesNotGuessApp(){
        JSONObject row=seed("WECHAT");assertNull(row.getString("appId"));
        JSONObject p=input("WECHAT");p.put("appId","APP2");JSONObject t=claim(service.sync(p,merchant)),r=success();r.put("complaint_list",new JSONArray(List.of(raw("WECHAT","C1"))));results.complete(t,"owner",r);
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM t_complaint",Integer.class));assertNull(service.detail(row.getLongValue("id"),merchant).getString("appId"));
    }
    @Test void exactOrderMatchDeterminesAppAndOtherMerchantsOrdersNeverLink(){
        db.update("INSERT INTO t_pay_order VALUES ('P1','APP2','M1','I1','huifupay','HF1','MO1',100,2),('P2','OTHER','M2','I1','huifupay','HF2','MO2',100,2)");
        var t=claim(service.sync(input("WECHAT"),merchant));var r=success();var raw=raw("WECHAT","C1");raw.put("out_trade_no","P1");raw.put("transaction_no","HF2");r.put("complaint_list",new JSONArray(List.of(raw)));results.complete(t,"owner",r);
        var detail=service.detail(service.repository().one("SELECT id FROM t_complaint").getLongValue("id"),merchant);
        assertEquals("APP2",detail.getString("appId"));assertEquals(1,detail.getJSONArray("orders").size());
    }
    @Test void channelFailureAllowsRetryWithoutMarkingComplaintCompleted(){
        long id=seed("WECHAT").getLongValue("id");var t=claim(service.command(id,"REPLY",reply(),merchant));
        results.complete(t,"owner",JSON.parseObject("{\"resp_code\":\"99999999\",\"resp_desc\":\"接口权限未开通\"}"));
        var d=service.detail(id,merchant);assertNull(d.get("pendingTaskId"));assertEquals("PENDING",d.getString("normalizedState"));assertEquals("PENDING",d.getString("localState"));
        assertEquals("FAILED",service.task(t.getLongValue("id"),merchant).getString("state"));assertNotNull(service.command(id,"REPLY",reply(),merchant));
    }
    @Test void duplicateCommandIsIdempotentButChangedPayloadIsRejected(){
        long id=seed("WECHAT").getLongValue("id");var p=reply();var a=service.command(id,"REPLY",p,merchant);var b=service.command(id,"REPLY",p,merchant);assertEquals(a.getLongValue("id"),b.getLongValue("id"));
        p.put("content","修改后的内容");assertThrows(BizException.class,()->service.command(id,"REPLY",p,merchant));
        assertThrows(BizException.class,()->service.command(id,"COMPLETE",reply(),merchant));
    }
    @Test void timeoutBlocksRepeatUntilExplicitVerifiedResolution(){
        long id=seed("WECHAT").getLongValue("id");var t=claim(service.command(id,"REPLY",reply(),merchant));results.fail(t,"owner","UNKNOWN","TIMEOUT","结果待核验");
        assertThrows(BizException.class,()->service.command(id,"REPLY",reply(),merchant));
        var p=reply();assertThrows(BizException.class,()->service.resolveUnknown(id,p,merchant));p.put("confirmed",true);service.resolveUnknown(id,p,merchant);
        assertNotNull(service.command(id,"REPLY",reply(),merchant));
    }
    @Test void successfulReplyDoesNotDeclareChannelCompleted(){
        long id=seed("WECHAT").getLongValue("id");var t=claim(service.command(id,"REPLY",reply(),merchant));results.complete(t,"owner",success());
        var d=service.detail(id,merchant);assertEquals("WAITING_CHANNEL",d.getString("localState"));assertEquals("PENDING",d.getString("normalizedState"));assertNull(d.get("pendingTaskId"));
        assertEquals("SUCCESS",service.task(t.getLongValue("id"),merchant).getString("state"));
    }
    @Test void crossMerchantResponseRollsBackWholePage(){
        var t=claim(service.sync(input("WECHAT"),merchant));var r=success();var bad=raw("WECHAT","C2");bad.put("huifu_id","H2");r.put("complaint_list",new JSONArray(List.of(raw("WECHAT","C1"),bad)));
        assertThrows(SecurityException.class,()->results.complete(t,"owner",r));assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM t_complaint",Integer.class));
    }
    @Test void syncContinuesAllPagesAndHistoryDeduplicates(){
        var t=claim(service.sync(input("WECHAT"),merchant));var r=success();var entries=new JSONArray();for(int n=0;n<50;n++)entries.add(raw("WECHAT","C"+n));r.put("complaint_list",entries);r.put("total_count","51");results.complete(t,"owner",r);
        var next=service.task(t.getLongValue("id"),merchant).getJSONObject("result");assertTrue(next.getLongValue("nextTaskId")>0);
        long id=service.repository().one("SELECT id FROM t_complaint ORDER BY id LIMIT 1").getLongValue("id");
        for(int n=0;n<2;n++){var h=claim(service.command(id,"HISTORY",reply(),merchant));var hr=success();hr.put("complaint_history_list","[{\"log_id\":\"L1\",\"operate_details\":\"协商中\"}]");results.complete(h,"owner",hr);}
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM t_complaint_record WHERE record_type='HISTORY'",Integer.class));
    }
    @Test void hotlineUsesStringAttachmentsAndPreventsRepeatReplies(){
        long id=seed("HOTLINE_400").getLongValue("id");var row=service.owned(id,merchant,false);var p=reply();p.put("urls",new JSONArray(List.of("https://example.com/proof.png")));
        var data=request("HOTLINE_400","REPLY",row,p);assertInstanceOf(String.class,data.get("attachment_list"));
        var t=claim(service.command(id,"REPLY",p,merchant));var response=success();response.put("trans_stat","F");results.complete(t,"owner",response);assertEquals("FAILED",service.task(t.getLongValue("id"),merchant).getString("state"));
        var q=claim(service.command(id,"QUERY",reply(),merchant));var qr=success();var raw=raw("HOTLINE_400","C1");raw.put("event","6");qr.put("complaints",new JSONArray(List.of(raw)));results.complete(q,"owner",qr);
        assertThrows(BizException.class,()->service.command(id,"REPLY",reply(),merchant));
    }
    @Test void disablingStopsNewOperationsButKeepsRecordsAndNotes(){
        long id=seed("WECHAT").getLongValue("id");db.update("UPDATE t_pay_interface_define SET is_support_complaint=0");
        assertThrows(BizException.class,()->service.command(id,"REPLY",reply(),merchant));assertThrows(BizException.class,()->service.sync(input("WECHAT"),merchant));
        var p=reply();p.put("localState","PROCESSING");assertEquals("PROCESSING",service.local(id,p,merchant,false).getString("localState"));
    }
    @Test void untrustedImagesAndAttachmentIdsCannotBeSubmitted(){
        long id=seed("WECHAT").getLongValue("id");var p=reply();p.put("mediaUrl","https://api.mch.weixin.qq.com/v3/merchant-service/images/not-owned");assertThrows(BizException.class,()->service.command(id,"PICTURE",p,merchant));
        var a=reply();a.put("attachmentIds",new JSONArray(List.of(999)));assertThrows(BizException.class,()->service.command(id,"REPLY",a,merchant));
    }
    @Test void staleWorkerCannotOverwriteTaskResult(){
        long id=seed("WECHAT").getLongValue("id");var t=claim(service.command(id,"REPLY",reply(),merchant));results.complete(t,"stale-worker",success());assertEquals("RUNNING",service.task(t.getLongValue("id"),merchant).getString("state"));
    }
    @Test void workerSendsDocumentedPathAndServerScopeOnly()throws Exception{
        var client=org.mockito.Mockito.mock(com.jeequan.jeepay.pay.channel.huifupay.HuifupayClient.class);
        var t=claim(service.sync(input("HOTLINE_400"),merchant));
        org.mockito.Mockito.when(client.post(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.any())).thenAnswer(inv->{JSONObject req=inv.getArgument(2);assertEquals("H1",req.getString("huifu_id"));assertEquals("20261201",req.getString("begin_date"));assertEquals(t.getString("reqSeqId"),req.getString("req_seq_id"));assertTrue(req.getString("req_date").matches("[0-9]{8}"));assertEquals("/hotline/complaint/ticket/query",inv.getArgument(1));var out=success();out.put("complaints",new JSONArray());return out;});
        new HuifupayComplaintWorker(service,results,client).execute(t,"owner");assertEquals("SUCCESS",service.task(t.getLongValue("id"),merchant).getString("state"));
    }
    @Test void workerMarksNetworkTimeoutUnknownInsteadOfRetryingReply()throws Exception{
        long id=seed("WECHAT").getLongValue("id");var t=claim(service.command(id,"REPLY",reply(),merchant));
        var client=org.mockito.Mockito.mock(com.jeequan.jeepay.pay.channel.huifupay.HuifupayClient.class);
        org.mockito.Mockito.when(client.post(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.any())).thenThrow(new com.jeequan.jeepay.pay.channel.huifupay.HuifupayHttpException(922));
        new HuifupayComplaintWorker(service,results,client).execute(t,"owner");
        assertEquals("UNKNOWN",service.task(t.getLongValue("id"),merchant).getString("state"));assertThrows(BizException.class,()->service.command(id,"REPLY",reply(),merchant));
    }
    @Test void workerRefusesChangedChannelAccountAndDisabledSwitch()throws Exception{
        var t=claim(service.sync(input("WECHAT"),merchant));db.update("UPDATE t_pay_interface_config SET if_params=? WHERE info_type=3 AND info_id='APP1'","{\"huifuId\":\"OTHER-HUIFU\"}");
        var client=org.mockito.Mockito.mock(com.jeequan.jeepay.pay.channel.huifupay.HuifupayClient.class);new HuifupayComplaintWorker(service,results,client).execute(t,"owner");
        org.mockito.Mockito.verifyNoInteractions(client);assertEquals("FAILED",service.task(t.getLongValue("id"),merchant).getString("state"));
        db.update("UPDATE t_pay_interface_config SET if_params=? WHERE info_type=3 AND info_id='APP1'","{\"huifuId\":\"H1\"}");var next=claim(service.sync(input("WECHAT"),merchant));db.update("UPDATE t_pay_interface_define SET is_support_complaint=0");new HuifupayComplaintWorker(service,results,client).execute(next,"owner");org.mockito.Mockito.verifyNoInteractions(client);
    }
    @Test void hotlineSuccessfulReplyRequiresRefreshBeforeAnotherReply(){
        long id=seed("HOTLINE_400").getLongValue("id");var t=claim(service.command(id,"REPLY",reply(),merchant));results.complete(t,"owner",success());
        assertThrows(BizException.class,()->service.command(id,"REPLY",reply(),merchant));
    }

    @Test void workerPollRecoversExpiredMutationLeaseWithoutResending(){
        long id=seed("WECHAT").getLongValue("id");var t=claim(service.command(id,"REPLY",reply(),merchant));
        db.update("UPDATE t_complaint_task SET lease_until=TIMESTAMP '2000-01-01 00:00:00' WHERE id=?",t.getLongValue("id"));
        var client=org.mockito.Mockito.mock(com.jeequan.jeepay.pay.channel.huifupay.HuifupayClient.class);
        new HuifupayComplaintWorker(service,results,client).poll();org.mockito.Mockito.verifyNoInteractions(client);
        assertEquals("UNKNOWN",service.task(t.getLongValue("id"),merchant).getString("state"));
    }

    @Test void huifuNoRecordsStringNullCompletesSyncSuccessfully()throws Exception{
        var client=org.mockito.Mockito.mock(com.jeequan.jeepay.pay.channel.huifupay.HuifupayClient.class);
        // 真实接口在 total_count=0 时返回 complaint_list="null"，不是 Java null。
        var response=success();response.put("total_count","0");response.put("complaint_list","null");
        org.mockito.Mockito.when(client.post(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.any())).thenReturn(response);
        var t=claim(service.sync(input("WECHAT"),merchant));new HuifupayComplaintWorker(service,results,client).execute(t,"owner");
        var result=service.task(t.getLongValue("id"),merchant);assertEquals("SUCCESS",result.getString("state"));assertEquals(0,result.getJSONObject("result").getIntValue("count"));
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM t_complaint",Integer.class));
    }
    @Test void emptyResponseVariantsAreArraysButMalformedOrMissingRecordsCannotSilentlySucceed(){
        for(String source:List.of("WECHAT","ALIPAY","HOTLINE_400"))for(Object value:Arrays.asList(null,"","  ","null"," null ","[]",new JSONArray())){
            var response=new JSONObject();response.put(source.equals("HOTLINE_400")?"complaints":"complaint_list",value);assertTrue(list(response,source).isEmpty());
        }
        for(Object value:List.of("{}","[invalid",new JSONObject(),123)){
            var response=new JSONObject();response.put("complaint_list",value);assertThrows(BizException.class,()->list(response,"WECHAT"));
        }
        var t=claim(service.sync(input("WECHAT"),merchant));var r=success();r.put("complaint_list","null");r.put("total_count","3");assertThrows(IllegalStateException.class,()->results.complete(t,"owner",r));
        assertEquals("RUNNING",service.task(t.getLongValue("id"),merchant).getString("state"));
    }
    @Test void localResponseFailureReportsStageWithoutLeakingExceptionText()throws Exception{
        var client=org.mockito.Mockito.mock(com.jeequan.jeepay.pay.channel.huifupay.HuifupayClient.class);
        var response=success();response.put("total_count","1");response.put("complaint_list","{}");
        org.mockito.Mockito.when(client.post(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.any())).thenReturn(response);
        var t=claim(service.sync(input("WECHAT"),merchant));new HuifupayComplaintWorker(service,results,client).execute(t,"owner");
        var result=service.task(t.getLongValue("id"),merchant);assertEquals("LOCAL_SAVE_RESULT_ERROR",result.getString("errorCode"));assertTrue(result.getString("errorDesc").contains("本地结果解析或保存失败"));assertFalse(result.getString("errorDesc").contains("权限"));
    }

}
