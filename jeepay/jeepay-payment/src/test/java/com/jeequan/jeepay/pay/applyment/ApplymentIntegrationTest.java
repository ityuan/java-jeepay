package com.jeequan.jeepay.pay.applyment;

import com.alibaba.fastjson.*;
import com.jeequan.jeepay.core.exception.BizException;
import com.jeequan.jeepay.core.model.applyment.*;
import com.jeequan.jeepay.service.impl.applyment.*;
import com.jeequan.jeepay.service.mapper.applyment.ApplymentRepository;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import javax.sql.DataSource;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

/** 独立内存库，真实事务代理；不连接用户数据库或真实渠道。 */
@SpringJUnitConfig(ApplymentIntegrationTest.Config.class)
class ApplymentIntegrationTest {
    @Configuration @EnableTransactionManagement(proxyTargetClass=true)
    static class Config {
        @Bean DataSource dataSource() {var ds=new JdbcDataSource();ds.setURL("jdbc:h2:mem:applyment;MODE=MySQL;DB_CLOSE_DELAY=-1");return ds;}
        @Bean JdbcTemplate jdbc(DataSource ds) {return new JdbcTemplate(ds);}
        @Bean PlatformTransactionManager tx(DataSource ds) {return new DataSourceTransactionManager(ds);}
        @Bean ApplymentRepository repo(JdbcTemplate jdbc) {return new ApplymentRepository(jdbc);}
        @Bean ApplymentRealNameService realNames(MchApplymentService s) {return new ApplymentRealNameService(s);}
        @Bean ApplymentCrypto crypto() {return new ApplymentCrypto();}
        com.jeequan.jeepay.service.impl.SysConfigService systemConfig() {
            var mock=org.mockito.Mockito.mock(com.jeequan.jeepay.service.impl.SysConfigService.class);
            var data=new com.jeequan.jeepay.core.model.DBApplicationConfig();data.setPaySiteUrl("https://pay.example.invalid");
            org.mockito.Mockito.when(mock.getDBApplicationConfig()).thenReturn(data);return mock;
        }
        @Bean MchApplymentService service(ApplymentRepository repo,ApplymentCrypto crypto) {return new MchApplymentService(repo,crypto,systemConfig());}
        @Bean ApplymentConfigService configService(MchApplymentService s) {return new ApplymentConfigService(s);}
        @Bean ApplymentResultService results(MchApplymentService s) {return new ApplymentResultService(s);}
        @Bean HuifupayApplymentNotifyService notifyService(MchApplymentService s) {return new HuifupayApplymentNotifyService(s);}
    }
    @Autowired MchApplymentService service;
    @Autowired ApplymentConfigService configs;
    @Autowired ApplymentResultService results;
    @Autowired ApplymentCrypto crypto;
    @Autowired ApplymentRealNameService realNames;
    @Autowired HuifupayApplymentNotifyService notifyService;
    @Autowired PlatformTransactionManager tx;
    final ApplymentActor merchant=new ApplymentActor("MCH",1L,"M1");
    final ApplymentActor manager=new ApplymentActor("MGR",9L,null);
    @BeforeEach void database() throws Exception {
        var db=service.repository().jdbc();db.execute("DROP ALL OBJECTS");
        db.execute("CREATE TABLE t_mch_info(mch_no VARCHAR(64) PRIMARY KEY,mch_name VARCHAR(64),isv_no VARCHAR(64),type INT,state INT)");
        db.execute("CREATE TABLE t_isv_info(isv_no VARCHAR(64) PRIMARY KEY,state INT)");
        db.execute("CREATE TABLE t_mch_app(app_id VARCHAR(64) PRIMARY KEY,app_name VARCHAR(64),mch_no VARCHAR(64),state INT,created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
        db.execute("CREATE TABLE t_pay_interface_config(id BIGINT AUTO_INCREMENT PRIMARY KEY,info_type INT,info_id VARCHAR(64),if_code VARCHAR(20),if_params VARCHAR(4096),if_rate DECIMAL(20,6),state INT,created_uid BIGINT,created_by VARCHAR(64),updated_uid BIGINT,updated_by VARCHAR(64),UNIQUE(info_type,info_id,if_code))");
        db.execute("CREATE TABLE t_sys_entitlement(ent_id VARCHAR(64),ent_name VARCHAR(32),menu_icon VARCHAR(32),menu_uri VARCHAR(128),component_name VARCHAR(32),ent_type VARCHAR(2),quick_jump INT,state INT,pid VARCHAR(32),ent_sort INT,sys_type VARCHAR(8),created_at TIMESTAMP,updated_at TIMESTAMP,PRIMARY KEY(ent_id,sys_type))");
        com.jeequan.jeepay.pay.support.InitSqlTestSupport.create(db,"t_pay_interface_define","t_mch_applyment","t_mch_applyment_revision","t_mch_applyment_log","t_mch_applyment_material","t_mch_applyment_app_binding","t_mch_applyment_task","t_mch_applyment_outbox","t_mch_applyment_realname");
        db.update("INSERT INTO t_isv_info VALUES ('I1',1)");
        db.update("INSERT INTO t_mch_info VALUES ('M1','测试商户','I1',2,1),('M2','其他商户','I1',2,1)");
        db.update("INSERT INTO t_mch_app(app_id,app_name,mch_no,state) VALUES ('APP1','应用一','M1',1),('APP2','应用二','M1',1),('OTHER','其他应用','M2',1)");
        db.update("INSERT INTO t_pay_interface_define(if_code,if_name,way_codes,state) VALUES ('huifupay','汇付斗拱','[]',1)");
        db.update("UPDATE t_pay_interface_define SET is_support_applyment=1,applyment_version=?,applyment_params=? WHERE if_code='huifupay'",HuifupayApplymentSchema.VERSION,Files.readString(Path.of("../docs/channel/huifupay/applyment-form.json")));
        db.update("INSERT INTO t_pay_interface_config(info_type,info_id,if_code,if_params,state) VALUES (1,'I1','huifupay',?,1)","{\"sysId\":\"isv-test\",\"productId\":\"product-test\",\"privateKey\":\"test-only\",\"huifuPublicKey\":\"test-only\",\"applymentUnionDebitFeeRate\":\"0.38\",\"applymentUnionCreditFeeRateUp\":\"0.60\",\"applymentUnionCreditFeeRateDown\":\"0.60\"}");
    }
    JSONObject request(String app) {
        var r=new JSONObject();r.put("appId",app);r.put("merchantType","ENT");r.put("schemaVersion",HuifupayApplymentSchema.VERSION);
        r.put("basic",JSON.parseObject("{\"reg_name\":\"测试企业\"}"));r.put("business",new JSONObject());return r;
    }
    JSONObject create() {return service.save(null,request("APP1"),merchant);}
    @Test void listWorksThroughStrictDruidWallFilterWithoutWeakeningSqlProtection() throws Exception {
        create(); service.save(null,request("OTHER"),manager);
        var wallConfig=new com.alibaba.druid.wall.WallConfig();
        wallConfig.setSelectWhereAlwayTrueCheck(true);
        var wall=new com.alibaba.druid.wall.WallFilter();wall.setDbType("mysql");wall.setConfig(wallConfig);
        try(var dataSource=new com.alibaba.druid.pool.DruidDataSource()) {
            dataSource.setUrl("jdbc:h2:mem:applyment;MODE=MySQL;DB_CLOSE_DELAY=-1");
            dataSource.setDriverClassName("org.h2.Driver");dataSource.setProxyFilters(List.of(wall));
            dataSource.init();
            var jdbc=new JdbcTemplate(dataSource);
            // 先重现原错误，证明测试实际经过严格防火墙，而非仅在 H2 上执行 SQL。
            assertThrows(org.springframework.dao.DataAccessException.class,()->jdbc.queryForObject("SELECT COUNT(*) FROM t_mch_applyment WHERE 1=1",Long.class));
            var filtered=new MchApplymentService(new ApplymentRepository(jdbc),crypto,new Config().systemConfig());
            assertEquals(2,filtered.list(manager,1,null,null).getIntValue("total"));
            assertEquals(1,filtered.list(manager,1,"APP1",null).getIntValue("total"));
            assertEquals("M2",filtered.list(manager,1,null,"M2").getJSONArray("records").getJSONObject(0).getString("mchNo"));
            assertEquals(0,filtered.list(merchant,1,null,"M2").getIntValue("total"));
            assertEquals(0,filtered.list(merchant,1,"OTHER",null).getIntValue("total"));
            assertTrue(filtered.list(manager,2,null,null).getJSONArray("records").isEmpty());
            assertEquals(0,filtered.list(manager,1,"APP1' OR '1'='1",null).getIntValue("total"));
        }
    }
    JSONObject ready() {
        var row=create();service.repository().jdbc().update("UPDATE t_mch_applyment SET basic_state='APPROVED',busi_state='OPENED',sign_state='SIGNED',channel_mch_no='HF-TEST' WHERE id=?",row.getLongValue("id"));return service.internal(row.getLongValue("id"));
    }
    @Test void freshDefinitionsRequireCompletePublishedFormsAndRevisionSnapshots() {
        JSONObject schema=service.configuredTemplate("huifupay");schema.remove("REALNAME");
        assertThrows(BizException.class,()->ApplymentDefinition.validate("huifupay",schema.toJSONString(),"incomplete-v1"));
        JSONObject row=create();
        assertThrows(org.springframework.dao.DataAccessException.class,()->service.repository().jdbc().update("UPDATE t_mch_applyment_revision SET schema_snapshot=NULL WHERE applyment_id=?",row.getLongValue("id")));
    }
    @Test void tenantCannotCreateReadOrUpdateAnotherMerchantsApplication() {
        assertThrows(BizException.class,()->service.save(null,request("OTHER"),merchant));
        var row=service.save(null,request("OTHER"),manager);long id=row.getLongValue("id");
        assertThrows(BizException.class,()->service.detail(id,merchant));
        assertThrows(BizException.class,()->service.form(id,merchant));
        assertThrows(BizException.class,()->configs.preview(id,merchant));
        assertEquals(0,service.list(merchant,1,null,null).getIntValue("total"));
        assertEquals(1,service.list(manager,1,null,null).getIntValue("total"));
    }
    @Test void differentAppsCanCreateIndependentApplicationsConcurrently() throws Exception {
        var executor=Executors.newFixedThreadPool(2);
        try {
            var tasks=List.<Callable<Boolean>>of(()->{try{service.save(null,request("APP1"),merchant);return true;}catch(BizException e){return false;}},()->{try{service.save(null,request("APP2"),merchant);return true;}catch(BizException e){return false;}});
            var futures=executor.invokeAll(tasks);assertEquals(2,futures.stream().filter(f->{try{return f.get();}catch(Exception e){throw new RuntimeException(e);}}).count());
        } finally {executor.shutdownNow();}
    }
    @Test void payloadEncryptedBoundToApplicationAndAbsentFromList() {
        var row=create();long id=row.getLongValue("id");
        var rev=service.repository().one("SELECT payload_cipher FROM t_mch_applyment_revision WHERE applyment_id=?",id);
        assertFalse(rev.getString("payloadCipher").contains("测试企业"));
        assertThrows(BizException.class,()->crypto.decrypt(rev.getString("payloadCipher"),"revision:999:1"));
        assertEquals("测试企业",service.form(id,merchant).getJSONObject("basic").getString("reg_name"));
        assertFalse(service.list(merchant,1,null,null).toJSONString().contains("测试企业"));
    }
    @Test void optimisticVersionAndServiceProviderScopeAreEnforced() {
        var row=create();long id=row.getLongValue("id");var change=request("APP1");change.put("version",0);
        assertThrows(BizException.class,()->service.save(id,change,merchant));
        service.repository().jdbc().update("UPDATE t_mch_info SET isv_no='I2' WHERE mch_no='M1'");
        assertThrows(BizException.class,()->configs.sync(id,new JSONObject(),merchant));
    }
    @Test void syncUsesInfoTypeThreeAndPreservesFeesStateAndUnknownFields() {
        var row=ready();long id=row.getLongValue("id");
        service.repository().jdbc().update("INSERT INTO t_pay_interface_config(info_type,info_id,if_code,if_params,if_rate,state) VALUES (3,'APP1','huifupay',?,0.006000,1)","{\"wxAppId\":\"wx-keep\",\"terminalDeviceData\":\"keep\",\"extra\":true}");
        configs.sync(id,new JSONObject(),merchant);configs.sync(id,new JSONObject(),merchant);
        var cfg=service.repository().one("SELECT * FROM t_pay_interface_config WHERE info_type=3 AND info_id='APP1'");
        assertEquals(1,cfg.getIntValue("state"));assertEquals("0.006000",cfg.getBigDecimal("ifRate").toPlainString());
        var params=JSON.parseObject(cfg.getString("ifParams"));assertEquals("HF-TEST",params.getString("huifuId"));assertEquals("wx-keep",params.getString("wxAppId"));assertTrue(params.getBooleanValue("extra"));
        assertEquals(1,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_app_binding",Integer.class));
        assertEquals(1,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_outbox",Integer.class));
    }
    @Test void firstSyncIsDisabledAndRequiresAllStages() {
        var row=create();long id=row.getLongValue("id");assertThrows(BizException.class,()->configs.sync(id,new JSONObject(),merchant));
        service.repository().jdbc().update("UPDATE t_mch_applyment SET basic_state='APPROVED',busi_state='OPENED',sign_state='SIGNED',channel_mch_no='HF-TEST' WHERE id=?",id);
        configs.sync(id,new JSONObject(),merchant);
        var cfg=service.repository().one("SELECT * FROM t_pay_interface_config WHERE info_type=3 AND info_id='APP1'");assertEquals(0,cfg.getIntValue("state"));assertNull(cfg.get("ifRate"));
    }
    @Test void conflictsRequireManagerAndCurrentDigest() {
        var row=ready();long id=row.getLongValue("id");
        service.repository().jdbc().update("INSERT INTO t_pay_interface_config(info_type,info_id,if_code,if_params,state) VALUES (3,'APP1','huifupay',?,0)","{\"huifuId\":\"OTHER-ACCOUNT\"}");
        assertThrows(BizException.class,()->configs.sync(id,new JSONObject(),merchant));
        var confirmation=configs.preview(id,manager);
        assertThrows(BizException.class,()->configs.sync(id,confirmation,merchant));
        configs.sync(id,confirmation,manager);
        assertEquals("SUCCESS",service.internal(id).getString("configState"));
    }
    @Test void outboxAndPaymentConfigurationRollbackTogether() {
        var row=ready();long id=row.getLongValue("id");
        assertThrows(IllegalStateException.class,()->new TransactionTemplate(tx).executeWithoutResult(status->{configs.sync(id,new JSONObject(),merchant);throw new IllegalStateException("模拟事务后续失败");}));
        assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_pay_interface_config WHERE info_type=3",Integer.class));
        assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_outbox",Integer.class));
    }
    @Test void lateSubmitResponseCannotDowngradeAlreadyApprovedCallbackQuery() {
        var row=create();long id=row.getLongValue("id");
        long taskId=service.enqueue(service.internal(id),"SUBMIT","test-submit",new JSONObject());
        service.repository().jdbc().update("UPDATE t_mch_applyment SET basic_state='APPROVED',channel_mch_no='HF-TEST',basic_apply_no='AP-HF' WHERE id=?",id);
        var response=JSON.parseObject("{\"resp_code\":\"90000000\",\"huifu_id\":\"HF-TEST\",\"apply_no\":\"AP-HF\"}");
        results.submitted(service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",taskId),response);
        assertEquals("APPROVED",service.internal(id).getString("basicState"));
    }
    void merchantRates(String ali,String wx) {
        JSONObject config=JSON.parseObject(service.repository().one("SELECT if_params FROM t_pay_interface_config WHERE info_type=1 AND info_id='I1'").getString("ifParams"));
        config.put("applymentAliFeeRate",ali);config.put("applymentWxFeeRate",wx);
        service.repository().jdbc().update("UPDATE t_pay_interface_config SET if_params=? WHERE info_type=1 AND info_id='I1'",config.toJSONString());
    }
    JSONObject selfBusiness() {
        JSONObject result=new JSONObject();result.put("agreement_info","{\"agreement_type\":\"0\"}");
        result.put("sign_user_info","{\"type\":\"LEGAL\",\"mobile_no\":\"13800000000\"}");
        result.put("ali_conf_list","[{\"pay_scene\":\"2\",\"is_check_real_name\":\"N\"}]");return result;
    }
    @Test void merchantCanFillBusinessButCannotSetFeesRulesOrSubchannels() {
        merchantRates("0.60","0.70");
        for(String field:HuifupayMerchantBusiness.CONTROLLED) {
            var r=request("APP1");JSONObject business=selfBusiness();JSONArray entries=JSON.parseArray(business.getString("ali_conf_list"));entries.getJSONObject(0).put(field,"0.01");business.put("ali_conf_list",entries.toJSONString());r.put("business",business);
            assertThrows(BizException.class,()->service.save(null,r,merchant));
        }
        assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment",Integer.class));
        var r=request("APP1");r.put("business",selfBusiness());r.put("autoOpenBusiness",false);
        var row=service.save(null,r,merchant);long id=row.getLongValue("id");
        assertTrue(service.form(id,merchant).getBooleanValue("autoOpenBusiness"));
        assertEquals("0.60",JSON.parseArray(service.snapshot(service.internal(id)).getJSONObject("business").getString("ali_conf_list")).getJSONObject(0).getString("fee_rate"));
        assertNull(JSON.parseArray(service.form(id,merchant).getJSONObject("business").getString("ali_conf_list")).getJSONObject(0).get("fee_rate"));
        JSONObject schema=service.schema("huifupay",id,merchant);assertNotNull(schema.getJSONArray("BUSINESS"));assertNotNull(schema.getJSONArray("WX_MERCHANT"));
        JSONObject field=schema.getJSONArray("BUSINESS").stream().map(v->(JSONObject)v).filter(v->"ali_conf_list".equals(v.getString("name"))).findFirst().orElseThrow();
        assertFalse(field.getJSONObject("definition").getJSONArray("fields").stream().map(v->((JSONObject)v).getString("name")).anyMatch(HuifupayMerchantBusiness.CONTROLLED::contains));
        assertTrue(service.schema("huifupay",id,manager).getJSONArray("BUSINESS").toJSONString().contains("fee_rate"));
    }
    @Test void operatorRateConfigurationRejectsInvalidRatesAndUsesPercentWithoutAnotherConversion() {
        for(String invalid:List.of("-0.01","100.01","0.601","NaN")) {
            JSONObject config=new JSONObject();config.put("applymentAliFeeRate",invalid);
            assertThrows(BizException.class,()->HuifupayMerchantBusiness.validateConfiguredRates(config));
        }
        JSONObject config=new JSONObject();config.put("applymentAliFeeRate","0.60");
        JSONObject business=selfBusiness();business.put("ali_conf_list","[{\"pay_scene\":\"1\"},{\"pay_scene\":\"2\"}]");
        JSONObject result=HuifupayMerchantBusiness.prepare(business,config,true);
        for(Object item:JSON.parseArray(result.getString("ali_conf_list")))assertEquals("0.60",((JSONObject)item).getString("fee_rate"));
        assertFalse(business.getString("ali_conf_list").contains("fee_rate"));
        business.put("agreement_info","{\"agreement_type\":\"1\"}");
        assertThrows(BizException.class,()->HuifupayMerchantBusiness.prepare(business,config,false));
    }
    @Test void failedBusinessOpeningMustReturnToPlatformReviewBeforeRetryAndUnknownCannotResubmit() {
        JSONObject row=reviewDraft();long id=row.getLongValue("id");
        service.repository().jdbc().update("UPDATE t_mch_applyment SET basic_state='APPROVED',channel_mch_no='SELF-HF' WHERE id=?",id);
        service.command(id,"OPEN",service.detail(id,merchant),merchant);assertEquals("PENDING",service.internal(id).getString("reviewState"));
        assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task",Integer.class));
        service.review(id,decision(id,"APPROVE"),manager);assertEquals("QUEUED",service.internal(id).getString("busiState"));
        assertThrows(BizException.class,()->service.command(id,"OPEN",service.detail(id,merchant),merchant));
        service.repository().jdbc().update("UPDATE t_mch_applyment SET busi_state='UNKNOWN' WHERE id=?",id);
        assertThrows(BizException.class,()->service.command(id,"OPEN",service.detail(id,merchant),merchant));
        service.repository().jdbc().update("UPDATE t_mch_applyment SET busi_state='REJECTED' WHERE id=?",id);
        service.command(id,"OPEN",service.detail(id,merchant),merchant);assertEquals("PENDING",service.internal(id).getString("reviewState"));
        service.review(id,decision(id,"APPROVE"),manager);assertEquals(2,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task WHERE task_type='OPEN'",Integer.class));
    }

    private String[] keys() throws Exception {
        var generator=java.security.KeyPairGenerator.getInstance("RSA");generator.initialize(2048);var pair=generator.generateKeyPair();
        return new String[]{Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded()),Base64.getEncoder().encodeToString(pair.getPublic().getEncoded())};
    }
    @Test void notifyIsVerifiedBoundToRequestAndOnlySchedulesTrustedQuery() throws Exception {
        var pair=keys();var cfg=JSON.parseObject(service.repository().one("SELECT if_params FROM t_pay_interface_config WHERE info_type=1").getString("ifParams"));
        cfg.put("privateKey",pair[0]);cfg.put("huifuPublicKey",pair[1]);service.repository().jdbc().update("UPDATE t_pay_interface_config SET if_params=? WHERE info_type=1",cfg.toJSONString());
        var row=create();long id=row.getLongValue("id");long task=service.enqueue(service.internal(id),"SUBMIT","notify-test",new JSONObject());
        var command=service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",task);
        service.repository().jdbc().update("UPDATE t_mch_applyment SET basic_state='UNKNOWN' WHERE id=?",id);
        var data=new JSONObject(true);data.put("req_seq_id",command.getString("reqSeqId"));data.put("req_date",command.getString("reqDate"));data.put("product_id","product-test");data.put("huifu_id","HF-TEST");data.put("apply_no","AP-HF");data.put("audit_status","Y");
        String sign=com.jeequan.jeepay.pay.channel.huifupay.HuifupayNotificationFixture.signRaw(data.toJSONString(),pair[0]);
        assertThrows(SecurityException.class,()->notifyService.receive(data.toJSONString(),"invalid"));
        String reordered=com.jeequan.jeepay.pay.channel.huifupay.HuifupaySignUtils.canonical(data.toJSONString());
        assertNotEquals(data.toJSONString(),reordered);
        assertThrows(SecurityException.class,()->notifyService.receive(reordered,sign));
        assertNull(service.internal(id).getString("channelMchNo"));
        assertEquals("RECV_ORD_ID_"+command.getString("reqSeqId"),notifyService.receive(data.toJSONString(),sign));
        notifyService.receive(data.toJSONString(),sign);
        assertEquals("UNKNOWN",service.internal(id).getString("basicState"));
        assertEquals(1,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task WHERE task_type='QUERY'",Integer.class));
        data.put("huifu_id","OTHER-ACCOUNT");String forged=com.jeequan.jeepay.pay.channel.huifupay.HuifupayNotificationFixture.signRaw(data.toJSONString(),pair[0]);
        assertThrows(SecurityException.class,()->notifyService.receive(data.toJSONString(),forged));
    }
    @Test void signedQueryWithDifferentMerchantCannotAdvanceTheApplication() {
        var row=create();long id=row.getLongValue("id");service.repository().jdbc().update("UPDATE t_mch_applyment SET channel_mch_no='EXPECTED',basic_apply_no='AP-HF' WHERE id=?",id);
        long task=service.enqueue(service.internal(id),"QUERY","query-test",new JSONObject());
        var data=JSON.parseObject("{\"resp_code\":\"00000000\",\"huifu_id\":\"OTHER\",\"apply_status\":\"Y\"}");
        assertThrows(SecurityException.class,()->results.queried(service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",task),data,null,new JSONObject()));
        assertEquals("DRAFT",service.internal(id).getString("basicState"));
    }
    @Test void browserCannotOverrideUpstreamIdentityOrCallbacks() {
        var request=request("APP1");request.getJSONObject("basic").put("upper_huifu_id","attacker");
        assertThrows(BizException.class,()->service.save(null,request,merchant));
        request.getJSONObject("basic").remove("upper_huifu_id");request.getJSONObject("basic").put("async_return_url","https://attacker.example");
        assertThrows(BizException.class,()->service.save(null,request,merchant));
    }

    private void completeBasic(JSONObject basic) {
        var schema=HuifupayApplymentSchema.schema().getJSONArray("ENT");
        for(int i=0;i<schema.size();i++) {
            var field=schema.getJSONObject(i);
            if(field.getBooleanValue("required"))basic.put(field.getString("name"),"测试");
        }
        basic.put("reg_name","测试企业");basic.put("ent_type","5");basic.put("mcc","5411");basic.put("scene_type","ONLINE");basic.put("busi_type","2");
        basic.put("license_validity_type","1");basic.put("license_begin_date","20200101");basic.put("found_date","20200101");
        basic.put("legal_cert_validity_type","1");basic.put("legal_cert_begin_date","20200101");basic.put("legal_cert_type","00");
        basic.put("contact_mobile_no","13800000000");basic.put("contact_email","test@example.invalid");
        basic.put("card_info","{\"card_type\":\"1\",\"card_name\":\"测试\",\"card_no\":\"test-card\"}");
    }
    private JSONObject reviewDraft() {
        JSONObject request=request("APP1");completeBasic(request.getJSONObject("basic"));
        request.getJSONObject("basic").keySet().removeIf(k->k.endsWith("_pic"));request.put("business",selfBusiness());
        JSONObject row=service.save(null,request,merchant);long id=row.getLongValue("id");
        for(String name:List.of("license_pic","legal_cert_front_pic","legal_cert_back_pic","settle_card_front_pic","settle_cert_front_pic","settle_cert_back_pic")) {
            JSONObject material=service.material(id,"F07",new byte[]{1},"image/png",merchant);
            request.getJSONObject("basic").put(name,material.getString("value"));
        }
        request.put("version",row.getLongValue("version"));service.save(id,request,merchant);return service.internal(id);
    }
    private JSONObject decision(long id,String decision) {
        JSONObject data=new JSONObject();data.put("version",service.detail(id,manager).getLongValue("version"));data.put("decision",decision);
        if("APPROVE".equals(decision)) {
            JSONObject business=service.snapshot(service.internal(id)).getJSONObject("business");
            JSONArray entries=JSON.parseArray(business.getString("ali_conf_list"));for(Object item:entries)((JSONObject)item).put("fee_rate","0.60");business.put("ali_conf_list",entries.toJSONString());data.put("business",business);
        }
        return data;
    }
    @Test void enterpriseCapitalIsConditionallyRequiredWithAReadableSubmissionError() {
        JSONObject row=reviewDraft();long id=row.getLongValue("id");JSONObject request=service.form(id,merchant);
        request.getJSONObject("basic").put("ent_type","3");request.getJSONObject("basic").remove("reg_capital");
        request.put("version",row.getLongValue("version"));request.put("schemaVersion",HuifupayApplymentSchema.VERSION);service.save(id,request,merchant);
        BizException error=assertThrows(BizException.class,()->service.command(id,"SUBMIT",service.detail(id,merchant),merchant));
        assertTrue(error.getMessage().contains("注册资本"));assertFalse(error.getMessage().contains("reg_capital"));assertEquals("DRAFT",service.internal(id).getString("reviewState"));
        request.getJSONObject("basic").put("ent_type","5");request.put("version",service.internal(id).getLongValue("version"));service.save(id,request,merchant);
        service.command(id,"SUBMIT",service.detail(id,merchant),merchant);assertEquals("PENDING",service.internal(id).getString("reviewState"));
    }
    @Test void platformReviewLocksSubmittedVersionRejectsWithReasonAndOnlyApprovalQueuesChannelWork() {
        JSONObject row=reviewDraft();long id=row.getLongValue("id");
        assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task",Integer.class));
        service.command(id,"SUBMIT",service.detail(id,merchant),merchant);
        assertEquals("PENDING",service.detail(id,merchant).getString("reviewState"));assertEquals("DRAFT",service.internal(id).getString("basicState"));
        assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task",Integer.class));
        assertThrows(BizException.class,()->service.command(id,"SUBMIT",service.detail(id,manager),manager));
        assertThrows(BizException.class,()->service.command(id,"CLOSE",service.detail(id,merchant),merchant));
        assertThrows(BizException.class,()->service.material(id,"F07",new byte[]{1},"image/png",merchant));
        JSONObject change=service.form(id,merchant);change.put("version",service.internal(id).getLongValue("version"));change.put("schemaVersion",HuifupayApplymentSchema.VERSION);
        assertThrows(BizException.class,()->service.save(id,change,merchant));
        assertThrows(BizException.class,()->service.review(id,decision(id,"APPROVE"),merchant));
        JSONObject rejection=decision(id,"REJECT");assertThrows(BizException.class,()->service.review(id,rejection,manager));rejection.put("reason","请补正证件图片");
        service.review(id,rejection,manager);assertEquals("请补正证件图片",service.detail(id,merchant).getString("reviewReason"));
        assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task",Integer.class));
        change.put("version",service.internal(id).getLongValue("version"));service.save(id,change,merchant);assertEquals("DRAFT",service.internal(id).getString("reviewState"));
        service.command(id,"SUBMIT",service.detail(id,merchant),merchant);
        JSONObject approval=decision(id,"APPROVE");int submittedRevision=service.internal(id).getIntValue("currentRevision");service.review(id,approval,manager);
        assertThrows(BizException.class,()->service.review(id,approval,manager));
        JSONObject current=service.internal(id);assertEquals("APPROVED",current.getString("reviewState"));assertEquals(manager.userId(),current.getLong("reviewedUid"));assertEquals(submittedRevision+1,current.getIntValue("currentRevision"));
        assertTrue(service.detail(id,merchant).getJSONArray("logs").stream().anyMatch(item->((JSONObject)item).getJSONObject("review")!=null&&"请补正证件图片".equals(((JSONObject)item).getJSONObject("review").getString("reason"))));
        String encrypted=service.repository().one("SELECT details_cipher FROM t_mch_applyment_log WHERE event_type='REVIEW_REJECT' AND applyment_id=?",id).getString("detailsCipher");assertNotNull(encrypted);assertFalse(encrypted.contains("请补正证件图片"));
        assertEquals(1,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task WHERE task_type='SUBMIT'",Integer.class));
        JSONObject task=service.repository().one("SELECT * FROM t_mch_applyment_task WHERE task_type='SUBMIT'");assertEquals("WAIT_MATERIAL",task.getString("state"));assertFalse(service.activateSubmission(task.getLongValue("id")));
        service.repository().jdbc().update("UPDATE t_mch_applyment_material SET state='SUCCESS',channel_file_id=CONCAT('FILE-',id) WHERE applyment_id=?",id);
        assertTrue(service.activateSubmission(task.getLongValue("id")));
        JSONObject sent=JSON.parseObject(crypto.decrypt(service.repository().one("SELECT request_cipher FROM t_mch_applyment_task WHERE id=?",task.getLongValue("id")).getString("requestCipher"),"task:"+task.getLongValue("id")));
        assertTrue(sent.getString("license_pic").startsWith("FILE-"));assertTrue(service.snapshot(current).getJSONObject("basic").getString("license_pic").startsWith("material:"));
        JSONObject nested=new JSONObject();JSONObject real=new JSONObject();real.put("file_id",service.snapshot(current).getJSONObject("basic").getString("license_pic"));JSONObject entry=new JSONObject();entry.put("al_real_name_info",real.toJSONString());JSONArray array=new JSONArray();array.add(entry);nested.put("ali_conf_list",array.toJSONString());service.resolveMaterials(id,nested);
        assertTrue(JSON.parseObject(JSON.parseArray(nested.getString("ali_conf_list")).getJSONObject(0).getString("al_real_name_info")).getString("file_id").startsWith("FILE-"));
    }
    @Test void missingRatesDoNotBlockMerchantReviewButApprovalNeedsConfirmedRatesAndFailedMaterialsAreLocalFailures() {
        JSONObject row=reviewDraft();long id=row.getLongValue("id");service.command(id,"SUBMIT",service.detail(id,merchant),merchant);
        JSONObject noRates=new JSONObject();noRates.put("version",service.internal(id).getLongValue("version"));noRates.put("decision","APPROVE");
        assertThrows(BizException.class,()->service.review(id,noRates,manager));assertEquals("PENDING",service.internal(id).getString("reviewState"));
        merchantRates("0.60",null);
        assertEquals("0.60",JSON.parseArray(service.form(id,manager).getJSONObject("business").getString("ali_conf_list")).getJSONObject(0).getString("fee_rate"));
        assertNull(JSON.parseArray(service.snapshot(service.internal(id)).getJSONObject("business").getString("ali_conf_list")).getJSONObject(0).get("fee_rate"));
        service.review(id,decision(id,"APPROVE"),manager);
        service.repository().jdbc().update("UPDATE t_mch_applyment_material SET state='FAILED' WHERE applyment_id=?",id);
        JSONObject task=service.repository().one("SELECT * FROM t_mch_applyment_task WHERE task_type='SUBMIT'");assertFalse(service.activateSubmission(task.getLongValue("id")));
        assertEquals("REJECTED",service.internal(id).getString("basicState"));assertEquals("LOCAL_MATERIAL_FAILED",service.internal(id).getString("lastErrorCode"));assertEquals("FAILED",service.repository().one("SELECT state FROM t_mch_applyment_task WHERE id=?",task.getLongValue("id")).getString("state"));
    }
    @Test void enterpriseWechatReviewCannotApproveWithoutMatchingCidAndAutoOpeningUsesConfirmedRule() {
        JSONObject row=reviewDraft();long id=row.getLongValue("id");JSONObject request=service.form(id,merchant);
        JSONObject basic=request.getJSONObject("basic");basic.put("ent_type","3");basic.put("reg_capital","10.00");
        basic.put("card_info","{\"card_type\":\"0\",\"card_name\":\"测试对公账户\",\"card_no\":\"test-account\"}");basic.put("reg_acct_pic",basic.getString("license_pic"));
        JSONObject business=selfBusiness();business.remove("ali_conf_list");business.put("short_name","测试企业");business.put("wx_conf_list","[{\"pay_scene\":\"4\",\"mcc\":\"5734\",\"is_check_real_name\":\"N\"}]");request.put("business",business);
        request.put("wxMerchantConfig",JSON.parseObject("{\"wx_woa_app_id\":\"wx1111111111111111\",\"wx_woa_path\":\"https://merchant.example/pay/\"}"));
        request.put("version",service.internal(id).getLongValue("version"));request.put("schemaVersion",HuifupayApplymentSchema.VERSION);service.save(id,request,merchant);service.command(id,"SUBMIT",service.detail(id,merchant),merchant);
        JSONObject approval=new JSONObject();approval.put("version",service.internal(id).getLongValue("version"));approval.put("decision","APPROVE");
        JSONObject confirmed=JSON.parseObject(business.toJSONString());JSONArray entries=JSON.parseArray(confirmed.getString("wx_conf_list"));entries.getJSONObject(0).put("fee_rate","0.70");confirmed.put("wx_conf_list",entries.toJSONString());approval.put("business",confirmed);
        assertTrue(assertThrows(BizException.class,()->service.review(id,approval,manager)).getMessage().contains("微信费率规则号"));assertEquals("PENDING",service.internal(id).getString("reviewState"));
        entries.getJSONObject(0).put("fee_rule_id","758");confirmed.put("wx_conf_list",entries.toJSONString());assertThrows(BizException.class,()->service.review(id,approval,manager));
        entries.getJSONObject(0).put("fee_rule_id","756");confirmed.put("wx_conf_list",entries.toJSONString());service.review(id,approval,manager);
        service.repository().jdbc().update("UPDATE t_mch_applyment SET basic_state='APPROVED',channel_mch_no='HF-CID' WHERE id=?",id);service.autoOpenAfterApproval(service.internal(id));
        JSONObject task=service.repository().one("SELECT * FROM t_mch_applyment_task WHERE applyment_id=? AND task_type='OPEN'",id);assertNotNull(task);
        JSONObject data=JSON.parseObject(crypto.decrypt(task.getString("requestCipher"),"task:"+task.getLongValue("id")));JSONObject wx=JSON.parseArray(data.getString("wx_conf_list")).getJSONObject(0);assertEquals("756",wx.getString("fee_rule_id"));assertEquals("0.70",wx.getString("fee_rate"));assertFalse(wx.containsKey("mcc"));
    }
    @Test void simultaneousReviewDecisionsCreateExactlyOneSubmission()throws Exception {
        JSONObject row=reviewDraft();long id=row.getLongValue("id");service.command(id,"SUBMIT",service.detail(id,merchant),merchant);JSONObject approval=decision(id,"APPROVE");
        var executor=Executors.newFixedThreadPool(2);
        try {
            Callable<Boolean> action=()->{try{service.review(id,approval,manager);return true;}catch(BizException e){return false;}};
            var outcomes=executor.invokeAll(List.of(action,action));assertNotEquals(outcomes.get(0).get(),outcomes.get(1).get());
            assertEquals(1,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task WHERE task_type='SUBMIT'",Integer.class));
        }finally{executor.shutdownNow();}
    }
    @Test void workerNeverSendsAnUnreviewedSubmissionOrMaterialToHuifu()throws Exception {
        JSONObject row=reviewDraft();long id=row.getLongValue("id");var adapter=org.mockito.Mockito.mock(HuifupayApplymentAdapter.class);
        var worker=new HuifupayApplymentWorker(service,adapter,results,configs,org.mockito.Mockito.mock(com.jeequan.jeepay.components.mq.vender.IMQSender.class),realNames);
        long task=service.enqueue(service.internal(id),"SUBMIT","forged-submit",new JSONObject());worker.execute(service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",task));
        JSONObject data=new JSONObject();data.put("materialId",1);long material=service.enqueue(service.internal(id),"MATERIAL","forged-material",data);worker.execute(service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",material));
        org.mockito.Mockito.verifyNoInteractions(adapter);assertEquals(2,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task WHERE state='CANCELED'",Integer.class));
    }
    @Test void fullDraftSubmissionOpeningQueryAndAutomaticConfigFlow() throws Exception { fullFlow(manager); }
    @Test void merchantSelfServiceIncludesAutoOpeningWechatConfigurationAndAppIdSync() throws Exception {
        merchantRates("0.60","0.60");fullFlow(merchant);
    }
    private void fullFlow(ApplymentActor actor) throws Exception {
        var data=request("APP1");data.put("autoOpenBusiness",true);
        var basic=data.getJSONObject("basic");
        completeBasic(basic);
        var business=JSON.parseObject("{\"wx_conf_list\":\"[{\\\"pay_scene\\\":\\\"1\\\",\\\"fee_rate\\\":\\\"0.60\\\"}]\",\"agreement_info\":\"{\\\"agreement_type\\\":\\\"0\\\",\\\"agreement_model\\\":\\\"TEST\\\"}\",\"sign_user_info\":\"{\\\"type\\\":\\\"LEGAL\\\",\\\"mobile_no\\\":\\\"13800000000\\\"}\"}");
        var wxScenes=new JSONArray();
        for(String scene:List.of("2","3","4","5")){JSONObject entry=new JSONObject();entry.put("pay_scene",scene);entry.put("fee_rate","0.60");entry.put("mcc","5411");wxScenes.add(entry);}
        business.put("wx_conf_list",wxScenes.toJSONString());
        data.put("wxMerchantConfig",JSON.parseObject("{\"wx_woa_app_id\":\"wx1111111111111111\",\"wx_woa_path\":\"https://merchant.example/pay/\",\"wx_applet_app_id\":\"wx2222222222222222\"}"));
        if(!actor.manager()) {
            business=HuifupayMerchantBusiness.editable(business);
            business.put("agreement_info","{\"agreement_type\":\"0\"}");
        }
        data.put("business",business);
        // 草稿允许缺少材料；模拟已经通过独立材料协议测试的上传结果。
        basic.keySet().removeIf(k->k.endsWith("_pic"));
        var created=service.save(null,data,actor);long id=created.getLongValue("id");
        for(String name:List.of("license_pic","legal_cert_front_pic","legal_cert_back_pic","settle_card_front_pic","settle_cert_front_pic","settle_cert_back_pic")) {
            long material=service.repository().insert("INSERT INTO t_mch_applyment_material(applyment_id,file_type,media_type,size_bytes,payload_cipher,file_hash,channel_file_id,state) VALUES (?,'F07','image/png',1,'encrypted','hash',?,'SUCCESS')",id,"FILE-"+name);
            basic.put(name,"material:"+material);
        }
        data.put("version",created.getLongValue("version"));service.save(id,data,actor);
        var adapter=org.mockito.Mockito.mock(HuifupayApplymentAdapter.class);
        org.mockito.Mockito.when(adapter.post(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.any())).thenAnswer(invocation->{
            String path=invocation.getArgument(1);JSONObject sent=invocation.getArgument(2);
            var response=new JSONObject();response.put("resp_code","00000000");response.put("huifu_id","HF-FLOW");
            if(path.equals(HuifupayApplymentAdapter.ENT)) {assertEquals("isv-test",sent.getString("upper_huifu_id"));assertEquals("FILE-license_pic",sent.getString("license_pic"));response.put("apply_no","BASIC-FLOW");}
            else if(path.equals(HuifupayApplymentAdapter.OPEN)) {assertEquals("[{\"debit_fee_rate\":\"0.38\",\"credit_fee_rate_up\":\"0.60\",\"credit_fee_rate_down\":\"0.60\"}]",sent.getString("union_conf_list"));assertEquals("HF-FLOW",sent.getString("huifu_id"));assertTrue(sent.getString("async_return_url").endsWith("/api/applyments/notify/huifupay"));response.put("apply_no","BUSI-FLOW");}
            else if(path.equals(HuifupayApplymentAdapter.STATUS)) {
                response.put("apply_status","Y");
                if("BUSI-FLOW".equals(sent.getString("apply_no"))) {
                    response.put("wx_conf_result_list",JSON.parseArray("[{\"wx_conf_status\":\"S\"}]"));
                    response.put("agreement_info_list",JSON.parseArray("[{\"agreement_type\":\"0\",\"con_stat\":\"5\"}]"));
                }
            } else if(path.equals("/v2/merchant/busi/config")) {
                assertTrue(Set.of("01","02").contains(sent.getString("fee_type")));assertEquals("wx1111111111111111",sent.getString("wx_woa_app_id"));assertEquals("wx2222222222222222",sent.getString("wx_applet_app_id"));response.put("apply_no","WX-CONFIG-OWN-NO");
            } else if(path.equals("/v2/merchant/busi/config/query")) {
                response.putAll(wechatConfigResponse(false));
            } else fail("Unexpected path: "+path);
            return response;
        });
        var worker=new HuifupayApplymentWorker(service,adapter,results,configs,org.mockito.Mockito.mock(com.jeequan.jeepay.components.mq.vender.IMQSender.class),realNames);
        // 开户资料齐全但业务配置缺失时，整次提交被阻止，不先发开户。
        data.put("version",service.internal(id).getLongValue("version"));data.put("business",new JSONObject());
        service.save(id,data,actor);
        assertThrows(BizException.class,()->service.command(id,"SUBMIT",service.detail(id,actor),actor));
        assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task",Integer.class));
        if(!actor.manager()) {
            business=HuifupayMerchantBusiness.editable(business);
            business.put("agreement_info","{\"agreement_type\":\"0\"}");
        }
        data.put("business",business);data.put("version",service.internal(id).getLongValue("version"));service.save(id,data,actor);
        service.command(id,"SUBMIT",service.detail(id,actor),actor);
        if(!actor.manager()) {
            assertEquals("PENDING",service.internal(id).getString("reviewState"));
            assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task",Integer.class));
            JSONObject approval=new JSONObject();approval.put("decision","APPROVE");approval.put("version",service.internal(id).getLongValue("version"));service.review(id,approval,manager);
        }
        worker.execute(service.repository().one("SELECT * FROM t_mch_applyment_task WHERE task_type='SUBMIT' AND applyment_id=?",id));
        assertEquals("NOT_STARTED",service.internal(id).getString("busiState"));
        assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task WHERE task_type='OPEN'",Integer.class));
        assertThrows(BizException.class,()->service.command(id,"SUBMIT",service.detail(id,actor),actor));
        long q1=service.enqueue(service.internal(id),"QUERY","flow-query-1",new JSONObject());worker.execute(service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",q1));
        assertEquals("APPROVED",service.internal(id).getString("basicState"));
        assertEquals("QUEUED",service.internal(id).getString("busiState"));
        worker.execute(service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",q1));
        assertEquals(1,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task WHERE task_type='OPEN'",Integer.class));
        worker.execute(service.repository().one("SELECT * FROM t_mch_applyment_task WHERE task_type='OPEN' AND applyment_id=?",id));
        long q2=service.enqueue(service.internal(id),"QUERY","flow-query-2",new JSONObject());worker.execute(service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",q2));
        assertEquals("OPENED",service.internal(id).getString("busiState"));assertEquals("BUSI-FLOW",service.internal(id).getString("busiApplyNo"));
        assertEquals("QUEUED",service.detail(id,actor).getString("wxConfigState"));
        assertNull(service.repository().one("SELECT * FROM t_pay_interface_config WHERE info_type=3 AND info_id='APP1'"));
        worker.execute(service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",q2));
        assertEquals(2,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task WHERE task_type='WX_CONFIG'",Integer.class));
        for(JSONObject task:service.repository().rows("SELECT * FROM t_mch_applyment_task WHERE task_type='WX_CONFIG' ORDER BY id"))worker.execute(task);
        assertEquals("REVIEWING",service.detail(id,actor).getString("wxConfigState"));
        assertNull(service.repository().one("SELECT * FROM t_pay_interface_config WHERE info_type=3 AND info_id='APP1'"));
        for(JSONObject task:service.repository().rows("SELECT * FROM t_mch_applyment_task WHERE task_type='WX_CONFIG_QUERY' ORDER BY id"))worker.execute(task);
        assertEquals("SUCCESS",service.detail(id,actor).getString("wxConfigState"));
        var completed=service.internal(id);assertEquals("OPENED",completed.getString("busiState"));assertEquals("SIGNED",completed.getString("signState"));assertEquals("SUCCESS",completed.getString("configState"));
        var config=service.repository().one("SELECT * FROM t_pay_interface_config WHERE info_type=3 AND info_id='APP1'");
        assertEquals("wx1111111111111111",JSON.parseObject(config.getString("ifParams")).getString("wxAppId"));
        assertEquals("wx2222222222222222",JSON.parseObject(config.getString("ifParams")).getString("wxLiteAppId"));
        assertEquals(0,config.getIntValue("state"));assertEquals("HF-FLOW",JSON.parseObject(config.getString("ifParams")).getString("huifuId"));
    }

    JSONObject wechatConfigResponse(boolean controlled) {
        JSONArray records=new JSONArray();
        for(String type:List.of("01","02")) {
            JSONObject record=new JSONObject();record.put("fee_type",type);record.put("bank_channel_no","10000001");
            JSONArray values=new JSONArray();
            for(String[] item:List.of(new String[]{"1","wx2222222222222222"},new String[]{"2","wx1111111111111111"},new String[]{"3","https://merchant.example/pay/"})) {
                JSONObject config=new JSONObject();config.put("config_type",item[0]);config.put("config_value",item[1]);if(controlled)config.put("control_flag","Y");values.add(config);
            }
            record.put("wx_config_list",values.toJSONString());records.add(record);
        }
        JSONObject response=new JSONObject();response.put("resp_code","00000000");response.put("atu_config_bo_list",records.toJSONString());return response;
    }
    JSONObject wechatPlanRequest() {
        JSONObject request=request("APP1");
        request.put("business",JSON.parseObject("{\"wx_conf_list\":\"[{\\\"pay_scene\\\":\\\"2\\\",\\\"fee_rate\\\":\\\"0.60\\\"},{\\\"pay_scene\\\":\\\"5\\\",\\\"fee_rate\\\":\\\"0.60\\\"}]\"}"));
        request.put("wxMerchantConfig",JSON.parseObject("{\"wx_woa_app_id\":\"wx1111111111111111\",\"wx_woa_path\":\"https://merchant.example/pay/\",\"wx_applet_app_id\":\"wx2222222222222222\",\"wx_woa_secret\":\"private-secret\"}"));
        return request;
    }
    JSONObject createWechatPlan() {
        JSONObject request=wechatPlanRequest();
        JSONObject row=service.save(null,request,manager);
        service.repository().jdbc().update("UPDATE t_mch_applyment SET basic_state='APPROVED',busi_state='OPENED',channel_mch_no='HF-WX' WHERE id=?",row.getLongValue("id"));
        row=service.internal(row.getLongValue("id"));service.enqueueWechatConfigs(row);return row;
    }
    @Test void openedWechatConfiguresAndSyncsAppIdsWhileOverallApplicationAndAgreementsArePending() throws Exception {
        JSONObject row=service.save(null,wechatPlanRequest(),manager);long id=row.getLongValue("id");
        service.repository().jdbc().update("UPDATE t_mch_applyment SET basic_state='APPROVED',busi_state='REVIEWING',sign_state='PROCESSING',channel_mch_no='HF-WX' WHERE id=?",id);
        service.enqueueWechatConfigs(service.internal(id));
        assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task WHERE task_type='WX_CONFIG'",Integer.class));
        long q=service.enqueue(service.internal(id),"QUERY","wx-before-overall",new JSONObject());
        JSONObject task=service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",q);
        JSONObject basic=JSON.parseObject("{\"resp_code\":\"00000000\",\"apply_status\":\"Y\"}");
        JSONObject business=JSON.parseObject("{\"resp_code\":\"00000000\",\"huifu_id\":\"HF-WX\",\"apply_status\":\"P\",\"wx_conf_result_list\":[{\"pay_scene\":\"2\",\"wx_conf_status\":\"S\"},{\"pay_scene\":\"5\",\"wx_conf_status\":\"S\"}],\"agreement_info_list\":[{\"agreement_type\":\"0\",\"con_stat\":\"3\"}]}");
        results.queried(task,basic,business,new JSONObject());
        results.queried(task,basic,business,new JSONObject());
        assertEquals(2,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task WHERE task_type='WX_CONFIG'",Integer.class));
        assertTrue(service.wechatBusinessOpened(service.internal(id)));
        var stale=service.internal(id);stale.put("currentRevision",stale.getIntValue("currentRevision")+1);
        assertFalse(service.wechatBusinessOpened(stale));
        var adapter=org.mockito.Mockito.mock(HuifupayApplymentAdapter.class);
        org.mockito.Mockito.when(adapter.post(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.eq("/v2/merchant/busi/config"),org.mockito.ArgumentMatchers.any()))
                .thenReturn(JSON.parseObject("{\"resp_code\":\"00000000\",\"huifu_id\":\"HF-WX\"}"));
        org.mockito.Mockito.when(adapter.post(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.eq("/v2/merchant/busi/config/query"),org.mockito.ArgumentMatchers.any())).thenReturn(wechatConfigResponse(false));
        var worker=new HuifupayApplymentWorker(service,adapter,results,configs,org.mockito.Mockito.mock(com.jeequan.jeepay.components.mq.vender.IMQSender.class),realNames);
        for(JSONObject t:service.repository().rows("SELECT * FROM t_mch_applyment_task WHERE task_type='WX_CONFIG'"))worker.execute(t);
        for(JSONObject t:service.repository().rows("SELECT * FROM t_mch_applyment_task WHERE task_type='WX_CONFIG_QUERY'"))worker.execute(t);
        assertEquals("SUCCESS",service.wechatConfigState(service.internal(id)));
        var cfg=service.repository().one("SELECT * FROM t_pay_interface_config WHERE info_type=3 AND info_id='APP1'");
        assertEquals("wx1111111111111111",JSON.parseObject(cfg.getString("ifParams")).getString("wxAppId"));
        assertEquals("wx2222222222222222",JSON.parseObject(cfg.getString("ifParams")).getString("wxLiteAppId"));
        assertEquals(0,cfg.getIntValue("state"));
        assertEquals("REVIEWING",service.internal(id).getString("busiState"));
        assertEquals("PROCESSING",service.internal(id).getString("signState"));
        assertNotEquals("SUCCESS",service.internal(id).getString("configState"));
    }
    @Test void wechatConfigurationRequiresVerifiedResultsAndFencesConcurrentLocalAppChanges() {
        JSONObject row=createWechatPlan();long id=row.getLongValue("id");
        assertTrue(service.form(id,merchant).containsKey("wxMerchantConfig"));
        assertFalse(service.detail(id,merchant).toJSONString().contains("private-secret"));
        assertThrows(BizException.class,()->configs.syncWechatAppIds(id));
        for(JSONObject source:service.repository().rows("SELECT * FROM t_mch_applyment_task WHERE task_type='WX_CONFIG'")) {
            results.wechatSubmitted(source,JSON.parseObject("{\"resp_code\":\"00000000\",\"huifu_id\":\"HF-WX\",\"apply_no\":\"OWN-WX-NO\"}"));
            JSONObject query=service.repository().one("SELECT * FROM t_mch_applyment_task WHERE task_type='WX_CONFIG_QUERY' AND applyment_id=? ORDER BY id DESC LIMIT 1",id);
            assertFalse(results.wechatQueried(query,source,wechatConfigResponse(true)));
            assertEquals("REVIEWING",service.repository().one("SELECT state FROM t_mch_applyment_task WHERE id=?",source.getLongValue("id")).getString("state"));
            assertTrue(results.wechatQueried(query,source,wechatConfigResponse(false)));
        }
        service.repository().jdbc().update("INSERT INTO t_pay_interface_config(info_type,info_id,if_code,if_params,if_rate,state) VALUES(3,'APP1','huifupay',?,0.007,1)","{\"wxAppId\":\"changed-by-other\",\"terminalDeviceData\":\"keep\"}");
        assertThrows(BizException.class,()->configs.syncWechatAppIds(id));
        assertEquals("changed-by-other",service.currentWechatIds("APP1").getString("wxAppId"));
        service.repository().jdbc().update("UPDATE t_pay_interface_config SET if_params=? WHERE info_type=3 AND info_id='APP1'","{\"terminalDeviceData\":\"keep\"}");
        configs.syncWechatAppIds(id);
        JSONObject config=service.repository().one("SELECT * FROM t_pay_interface_config WHERE info_type=3 AND info_id='APP1'");
        JSONObject params=JSON.parseObject(config.getString("ifParams"));
        assertEquals("wx1111111111111111",params.getString("wxAppId"));assertEquals("wx2222222222222222",params.getString("wxLiteAppId"));assertEquals("keep",params.getString("terminalDeviceData"));
        assertEquals(1,config.getIntValue("state"));assertEquals(0,config.getBigDecimal("ifRate").compareTo(new java.math.BigDecimal("0.007")));assertFalse(params.toJSONString().contains("private-secret"));
        assertNull(service.internal(id).getString("busiApplyNo"));assertNull(service.internal(id).getString("basicApplyNo"));
    }

    @Test void unknownWechatConfigurationOnlySchedulesVerificationAndExplicitQueryFailureDoesNotReopenBusiness() {
        JSONObject row=createWechatPlan();long id=row.getLongValue("id");
        JSONObject source=service.repository().one("SELECT * FROM t_mch_applyment_task WHERE task_type='WX_CONFIG' ORDER BY id LIMIT 1");
        results.wechatSubmitted(source,JSON.parseObject("{\"resp_code\":\"99999999\",\"resp_desc\":\"unknown\"}"));
        assertEquals("UNKNOWN",service.repository().one("SELECT state FROM t_mch_applyment_task WHERE id=?",source.getLongValue("id")).getString("state"));
        service.enqueueWechatConfigs(row);service.enqueueWechatConfigs(row);
        assertEquals(2,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task WHERE task_type='WX_CONFIG'",Integer.class));
        JSONObject query=service.repository().one("SELECT * FROM t_mch_applyment_task WHERE task_type='WX_CONFIG_QUERY' ORDER BY id LIMIT 1");
        JSONObject expected=JSON.parseObject(crypto.decrypt(source.getString("requestCipher"),"task:"+source.getLongValue("id")));
        expected.put("business_desc","AppID 主体不匹配");expected.put("bank_message","核对主体");
        JSONArray failed=new JSONArray();failed.add(expected);JSONObject response=new JSONObject();response.put("resp_code","00000000");response.put("atu_config_bo_fail_list",failed.toJSONString());
        assertFalse(results.wechatQueried(query,source,response));
        assertEquals("FAILED",service.repository().one("SELECT state FROM t_mch_applyment_task WHERE id=?",source.getLongValue("id")).getString("state"));
        assertEquals("OPENED",service.internal(id).getString("busiState"));assertNull(service.repository().one("SELECT * FROM t_pay_interface_config WHERE info_type=3 AND info_id='APP1'"));
    }

    @Test void automaticOpeningRequiresFrozenOperatorConfirmationAndNeverRetriesUnknownOrFailedOpening() {
        var data=request("APP1");data.put("autoOpenBusiness",true);
        data.put("business",JSON.parseObject("{\"agreement_info\":\"{\\\"agreement_type\\\":\\\"1\\\"}\",\"ali_conf_list\":\"[{\\\"pay_scene\\\":\\\"2\\\",\\\"fee_rate\\\":\\\"0.70\\\"}]\"}"));
        var row=service.save(null,data,manager);long id=row.getLongValue("id");
        assertTrue(service.autoOpenRequested(id));
        assertTrue(service.form(id,merchant).containsKey("autoOpenBusiness"));
        assertThrows(BizException.class,()->service.command(id,"SUBMIT",service.detail(id,merchant),merchant));
        service.repository().jdbc().update("UPDATE t_mch_applyment SET basic_state='APPROVED',channel_mch_no='HF-AUTO' WHERE id=?",id);
        service.autoOpenAfterApproval(service.internal(id));
        assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task WHERE task_type='OPEN'",Integer.class));
        service.repository().jdbc().update("UPDATE t_mch_applyment_revision SET frozen_at=CURRENT_TIMESTAMP WHERE applyment_id=?",id);
        for(String state:List.of("REJECTED","UNKNOWN","QUEUED","REVIEWING","OPENED")) {
            service.repository().jdbc().update("UPDATE t_mch_applyment SET busi_state=? WHERE id=?",state,id);
            service.autoOpenAfterApproval(service.internal(id));
        }
        assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task WHERE task_type='OPEN'",Integer.class));
        for(String state:List.of("DRAFT","REVIEWING","UNKNOWN","REJECTED")) {
            service.repository().jdbc().update("UPDATE t_mch_applyment SET basic_state=?,busi_state='NOT_STARTED' WHERE id=?",state,id);
            service.autoOpenAfterApproval(service.internal(id));
        }
        assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task WHERE task_type='OPEN'",Integer.class));
    }

    @Test void verifiedQueryAllowsDocumentedOptionalMerchantEcho() {
        var row=create();long id=row.getLongValue("id");service.repository().jdbc().update("UPDATE t_mch_applyment SET channel_mch_no='EXPECTED',basic_apply_no='AP-HF',basic_state='REVIEWING' WHERE id=?",id);
        long task=service.enqueue(service.internal(id),"QUERY","optional-echo",new JSONObject());
        var response=JSON.parseObject("{\"resp_code\":\"00000000\",\"apply_status\":\"N\"}");
        results.queried(service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",task),response,null,new JSONObject());
        assertEquals("REJECTED",service.internal(id).getString("basicState"));
    }

    @Test void acceptedAccountWithoutApplyNumberQueriesMerchantDetailAndDoesNotEnablePayments() throws Exception {
        var row=create(); long id=row.getLongValue("id");
        long submit=service.enqueue(service.internal(id),"SUBMIT","without-apply",new JSONObject());
        results.submitted(service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",submit),
                JSON.parseObject("{\"resp_code\":\"00000000\",\"huifu_id\":\"HF-DETAIL\"}"));
        assertEquals("REVIEWING",service.internal(id).getString("basicState"));
        assertNull(service.internal(id).getString("basicApplyNo"));
        var adapter=org.mockito.Mockito.mock(HuifupayApplymentAdapter.class);
        org.mockito.Mockito.when(adapter.post(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.any())).thenAnswer(inv->{
            assertEquals(HuifupayApplymentAdapter.DETAIL,inv.getArgument(1));
            JSONObject sent=inv.getArgument(2); assertEquals("HF-DETAIL",sent.getString("huifu_id")); assertFalse(sent.containsKey("apply_no"));
            var response=JSON.parseObject("{\"resp_code\":\"00000000\",\"mer_stat\":\"NORMAL\",\"upper_huifu_id\":\"isv-test\",\"product_id\":\"product-test\"}");
            response.put("ext_mer_id",row.getString("applymentNo"));return response;
        });
        service.command(id,"QUERY",service.detail(id,manager),manager);
        var worker=new HuifupayApplymentWorker(service,adapter,results,configs,org.mockito.Mockito.mock(com.jeequan.jeepay.components.mq.vender.IMQSender.class),realNames);
        worker.execute(service.repository().one("SELECT * FROM t_mch_applyment_task WHERE applyment_id=? AND task_type='QUERY'",id));
        var latest=service.internal(id);
        assertEquals("APPROVED",latest.getString("basicState"));
        assertEquals("NOT_STARTED",latest.getString("busiState"));
        assertEquals("UNKNOWN",latest.getString("signState"));
        assertEquals("NOT_READY",latest.getString("configState"));
        assertNull(latest.getString("basicApplyNo"));
        assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_pay_interface_config WHERE info_type=3",Integer.class));
    }

    @Test void merchantDetailRejectsMismatchedOwnershipAndDoesNotInferApprovalFromExistence() {
        var row=create();long id=row.getLongValue("id");
        service.repository().jdbc().update("UPDATE t_mch_applyment SET channel_mch_no='HF-DETAIL',basic_state='UNKNOWN' WHERE id=?",id);
        long task=service.enqueue(service.internal(id),"QUERY","detail-ownership",new JSONObject());
        var command=service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",task);
        var detail=JSON.parseObject("{\"resp_code\":\"00000000\",\"huifu_id\":\"HF-DETAIL\",\"mer_stat\":\"NORMAL\",\"upper_huifu_id\":\"isv-test\",\"product_id\":\"product-test\"}");
        detail.put("ext_mer_id",row.getString("applymentNo"));
        for(String field:List.of("ext_mer_id","huifu_id","upper_huifu_id","product_id","resp_code")) {
            var wrong=JSON.parseObject(detail.toJSONString());wrong.put(field,"OTHER");
            assertThrows(RuntimeException.class,()->results.queried(command,null,null,wrong));
            assertEquals("UNKNOWN",service.internal(id).getString("basicState"));
        }
        detail.remove("mer_stat");results.queried(command,null,null,detail);
        assertEquals("UNKNOWN",service.internal(id).getString("basicState"));
        detail.put("mer_stat","CANCEL");results.queried(command,null,null,detail);
        assertEquals("UNKNOWN",service.internal(id).getString("basicState"));
    }

    @Test void explicitBusinessFailureCanRetrySameRevisionAndSurvivesBasicQuery() {
        var row=create();long id=row.getLongValue("id");
        var draft=service.snapshot(row);draft.put("business",JSON.parseObject("{\"agreement_info\":\"{\\\"agreement_type\\\":\\\"1\\\"}\",\"ali_conf_list\":\"[{\\\"pay_scene\\\":\\\"2\\\",\\\"fee_rate\\\":\\\"0.70\\\"}]\"}"));
        var edit=request("APP1");edit.put("business",draft.getJSONObject("business"));edit.put("version",row.getLongValue("version"));
        service.save(id,edit,manager);
        service.repository().jdbc().update("UPDATE t_mch_applyment SET basic_state='APPROVED',channel_mch_no='HF-RETRY' WHERE id=?",id);
        var command=service.detail(id,manager);service.command(id,"OPEN",command,manager);
        var first=service.repository().one("SELECT * FROM t_mch_applyment_task WHERE applyment_id=? AND task_type='OPEN'",id);
        results.submitted(first,JSON.parseObject("{\"resp_code\":\"99999999\",\"resp_desc\":\"支付宝入驻渠道号未配置，请联系客服配置\"}"));
        assertEquals("REJECTED",service.internal(id).getString("busiState"));
        assertEquals("FAILED",service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",first.getLongValue("id")).getString("state"));
        long query=service.enqueue(service.internal(id),"QUERY","preserve-business-error",new JSONObject());
        var detail=JSON.parseObject("{\"resp_code\":\"00000000\",\"mer_stat\":\"NORMAL\"}");detail.put("ext_mer_id",row.getString("applymentNo"));
        results.queried(service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",query),null,null,detail);
        assertEquals("99999999",service.internal(id).getString("lastErrorCode"));
        var retry=service.detail(id,manager);int revision=retry.getIntValue("currentRevision");
        service.command(id,"OPEN",retry,manager);
        assertThrows(BizException.class,()->service.command(id,"OPEN",retry,manager));
        var second=service.repository().one("SELECT * FROM t_mch_applyment_task WHERE applyment_id=? AND task_type='OPEN' AND id<>?",id,first.getLongValue("id"));
        assertNotEquals(first.getString("reqSeqId"),second.getString("reqSeqId"));
        assertEquals(revision,second.getIntValue("revisionNo"));
        assertEquals("QUEUED",service.internal(id).getString("busiState"));
        assertNull(service.internal(id).getString("lastErrorCode"));
    }

    @Test void nineDigitSignerFailureIsRejectedAndAllowsEditingBusinessWithoutReopeningAccount() {
        var row=create();long id=row.getLongValue("id");
        service.repository().jdbc().update("UPDATE t_mch_applyment SET basic_state='APPROVED',channel_mch_no='HF-SIGNER' WHERE id=?",id);
        long task=service.enqueue(service.internal(id),"OPEN","signer-failure",new JSONObject());
        results.submitted(service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",task),
                JSON.parseObject("{\"resp_code\":\"000000120\",\"resp_desc\":\"签约人三要素认证失败\"}"));
        var current=service.internal(id);
        assertEquals("REJECTED",current.getString("busiState"));
        assertEquals("APPROVED",current.getString("basicState"));
        assertEquals("000000120",current.getString("lastErrorCode"));
        assertEquals("FAILED",service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",task).getString("state"));
        var edit=request("APP1");edit.put("version",current.getLongValue("version"));
        assertDoesNotThrow(()->service.save(id,edit,manager));
        assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task WHERE applyment_id=? AND task_type='SUBMIT'",Integer.class,id));
    }

    @Test void processingBusinessReplyStillBlocksResubmissionAndOpeningIsIndependent() {
        var row=create();long id=row.getLongValue("id");
        service.repository().jdbc().update("UPDATE t_mch_applyment SET basic_state='APPROVED',channel_mch_no='HF-PENDING' WHERE id=?",id);
        long task=service.enqueue(service.internal(id),"OPEN","pending-business",new JSONObject());
        var command=service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",task);
        for(String code:List.of("00000002","00000113")) {
            results.submitted(command,JSON.parseObject("{\"resp_code\":\""+code+"\"}"));
            assertEquals("UNKNOWN",service.internal(id).getString("busiState"));
            assertThrows(BizException.class,()->service.command(id,"OPEN",service.detail(id,manager),manager));
        }
        long basic=service.enqueue(service.internal(id),"SUBMIT","unknown-basic",new JSONObject());
        service.repository().jdbc().update("UPDATE t_mch_applyment SET basic_state='QUEUED' WHERE id=?",id);
        results.submitted(service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",basic),JSON.parseObject("{\"resp_code\":\"99999999\"}"));
        assertEquals("UNKNOWN",service.internal(id).getString("basicState"));
    }

    private JSONObject realNameReady(String channel, String scene, String auto) {
        var row=ready();long id=row.getLongValue("id");
        var cfg=new JSONObject();cfg.put("pay_scene",scene);cfg.put("pay_channel_id","SUB-1");cfg.put("is_check_real_name",auto);
        var list=new JSONArray();list.add(cfg);var payload=new JSONObject();payload.put("WX".equals(channel)?"wx_conf_list":"ali_conf_list",list.toJSONString());
        long task=service.enqueue(row,"OPEN","realname-source",payload);
        results.submitted(service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",task),JSON.parseObject("{\"resp_code\":\"00000000\",\"huifu_id\":\"HF-TEST\",\"apply_no\":\"BUSINESS-ONLY\"}"));
        service.repository().jdbc().update("UPDATE t_mch_applyment_task SET state='SUCCESS' WHERE id=?",task);
        return realNames.load(id,manager).getJSONArray("records").getJSONObject(0);
    }
    private JSONObject realNameCommand(JSONObject r, JSONObject params) {
        var command=new JSONObject();command.put("version",r.getLongValue("version"));command.put("parameters",params);return command;
    }
    private JSONObject pendingRealNameTask(long rid) {
        var row=service.repository().one("SELECT pending_task_id FROM t_mch_applyment_realname WHERE id=?",rid);
        return service.repository().one("SELECT * FROM t_mch_applyment_task WHERE id=?",row.getLongValue("pendingTaskId"));
    }
    @Test void manualRealNameUsesIndependentTaskAndBlocksDoubleSubmitAndForeignMerchant() throws Exception {
        var r=realNameReady("WX","4","N");long rid=r.getLongValue("id");assertFalse(r.getBooleanValue("canApply"));assertEquals("01",r.getString("payScene"));
        realNames.command(1,rid,false,realNameCommand(r,null),manager);
        realNames.complete(pendingRealNameTask(rid),JSON.parseObject("{\"resp_code\":\"00000000\",\"applyment_stat\":\"APPLYMENT_STATE_NOAPPLY\"}"));
        r=realNames.load(1,manager).getJSONArray("records").getJSONObject(0);assertTrue(r.getBooleanValue("canApply"));
        assertThrows(BizException.class,()->realNames.form(1,rid,new ApplymentActor("MCH",2L,"M2")));
        var params=JSON.parseObject("{\"name\":\"测试联系人\",\"mobile\":\"13800000000\",\"id_card_number\":\"123456789012345678\",\"contact_type\":\"LEGAL\"}");
        var command=realNameCommand(r,params);realNames.command(1,rid,true,command,manager);
        assertThrows(BizException.class,()->realNames.command(1,rid,true,command,manager));
        var task=pendingRealNameTask(rid);assertEquals("REALNAME_APPLY",task.getString("taskType"));
        var context=realNames.context(task);assertEquals("HF-TEST",context.getJSONObject("data").getString("huifu_id"));assertEquals("SUB-1",context.getJSONObject("data").getString("pay_channel_id"));
        assertEquals("01",context.getJSONObject("data").getString("pay_scene"));assertFalse(context.getJSONObject("data").containsKey("apply_no"));
        var adapter=org.mockito.Mockito.mock(HuifupayApplymentAdapter.class);
        org.mockito.Mockito.when(adapter.post(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.eq("/v2/merchant/busi/realname"),org.mockito.ArgumentMatchers.any())).thenReturn(JSON.parseObject("{\"resp_code\":\"00000000\",\"applyment_id\":\"WX-REALNAME-ONLY\"}"));
        var worker=new HuifupayApplymentWorker(service,adapter,results,configs,org.mockito.Mockito.mock(com.jeequan.jeepay.components.mq.vender.IMQSender.class),realNames);
        worker.execute(task);
        var updated=realNames.load(1,manager).getJSONArray("records").getJSONObject(0);
        assertEquals("SUBMITTED",updated.getString("state"));assertEquals("WX-REALNAME-ONLY",updated.getString("channelApplymentId"));assertFalse(updated.getBooleanValue("canApply"));
        assertEquals("BUSINESS-ONLY",service.internal(1).getString("busiApplyNo"));
        assertEquals(params.toJSONString(),realNames.form(1,rid,manager).toJSONString());
    }
    @Test void automaticRealNameMustQueryAndOnlyDefiniteRejectionEnablesReapply() {
        var r=realNameReady("ALI","1","Y");long rid=r.getLongValue("id");assertEquals("AUTO_PENDING",r.getString("state"));assertFalse(r.getBooleanValue("canApply"));
        var firstCommand=realNameCommand(r,new JSONObject());
        assertThrows(BizException.class,()->realNames.command(1,rid,true,firstCommand,manager));
        realNames.command(1,rid,false,realNameCommand(r,null),manager);var task=pendingRealNameTask(rid);
        realNames.complete(task,JSON.parseObject("{\"resp_code\":\"00000000\",\"order_status\":\"NOT_APPLY\"}"));
        r=realNames.load(1,manager).getJSONArray("records").getJSONObject(0);assertFalse(r.getBooleanValue("canApply"));
        realNames.command(1,rid,false,realNameCommand(r,null),manager);task=pendingRealNameTask(rid);
        realNames.complete(task,JSON.parseObject("{\"resp_code\":\"00000000\",\"order_status\":\"AUDIT_REJECT\",\"order_no\":\"ALI-ONLY\",\"reject_reason\":[{\"fail_param\":\"cert_number\",\"fail_reason\":\"资料需补正\"}]}"));
        r=realNames.load(1,manager).getJSONArray("records").getJSONObject(0);assertTrue(r.getBooleanValue("canApply"));assertEquals("REJECTED",r.getString("state"));
        var contact=JSON.parseObject("{\"id_card_number\":\"123456789012345678\"}");var params=new JSONObject();params.put("contact_person_info",contact.toJSONString());
        realNames.command(1,rid,true,realNameCommand(r,params),manager);task=pendingRealNameTask(rid);
        realNames.failed(task,"HF_TIMEOUT");
        r=realNames.load(1,manager).getJSONArray("records").getJSONObject(0);assertEquals("UNKNOWN",r.getString("state"));assertFalse(r.getBooleanValue("canApply"));
    }
    @Test void realNameQuerySeparatesAuditFromAuthorizationAndRejectsWrongChannel() {
        var r=realNameReady("WX","1","Y");long rid=r.getLongValue("id");
        realNames.command(1,rid,false,realNameCommand(r,null),manager);var task=pendingRealNameTask(rid);
        assertThrows(SecurityException.class,()->realNames.complete(task,JSON.parseObject("{\"resp_code\":\"00000000\",\"huifu_id\":\"OTHER\",\"applyment_stat\":\"APPLYMENT_STATE_PASSED\"}")));
        assertThrows(SecurityException.class,()->realNames.complete(task,JSON.parseObject("{\"resp_code\":\"00000000\",\"pay_channel_id\":\"OTHER\",\"applyment_stat\":\"APPLYMENT_STATE_PASSED\"}")));
        assertThrows(SecurityException.class,()->realNames.complete(task,JSON.parseObject("{\"resp_code\":\"00000000\",\"product_id\":\"OTHER\",\"applyment_stat\":\"APPLYMENT_STATE_PASSED\"}")));
        assertThrows(SecurityException.class,()->realNames.complete(task,JSON.parseObject("{\"resp_code\":\"00000000\",\"pay_scene\":\"01\",\"applyment_stat\":\"APPLYMENT_STATE_PASSED\"}")));
        assertNotNull(service.repository().one("SELECT * FROM t_mch_applyment_realname WHERE id=?",rid).get("pendingTaskId"));
        realNames.complete(task,JSON.parseObject("{\"resp_code\":\"00000000\",\"huifu_id\":\"HF-TEST\",\"pay_channel_id\":\"SUB-1\",\"applyment_stat\":\"APPLYMENT_STATE_PASSED\",\"authorize_stat\":\"0\"}"));
        r=realNames.load(1,manager).getJSONArray("records").getJSONObject(0);
        assertEquals("PASSED",r.getString("state"));assertEquals("0",r.getString("authorizeState"));assertFalse(r.getBooleanValue("canApply"));
        assertEquals("OPENED",service.internal(1).getString("busiState"));
    }
    @Test void realNameInitializationIsIdempotentAndUnsupportedSceneCannotBeSent() {
        var r=realNameReady("ALI","2","N");long rid=r.getLongValue("id");
        assertFalse(r.getBooleanValue("supported"));assertFalse(r.getBooleanValue("canApply"));
        realNames.load(1,manager);assertEquals(1,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_realname",Integer.class));
        assertThrows(BizException.class,()->realNames.command(1,rid,false,realNameCommand(r,null),manager));
        service.repository().jdbc().update("UPDATE t_mch_applyment SET busi_state='REVIEWING' WHERE id=1");
        assertThrows(BizException.class,()->realNames.load(1,manager));
    }
    @Test void definitionSnapshotsRemainStableAndCatalogUsesMerchantScope() {
        JSONObject schema=service.configuredTemplate("huifupay");schema.put("version","v2");schema.getJSONArray("ENT").getJSONObject(0).put("label","已保存版本字段");
        service.repository().jdbc().update("UPDATE t_pay_interface_define SET applyment_params=?,applyment_version='v2',if_name='汇付斗拱' WHERE if_code='huifupay'",schema.toJSONString());
        JSONObject req=request("APP1");req.put("schemaVersion","v2");req.put("ifCode","huifupay");JSONObject row=service.save(null,req,merchant);
        assertEquals("已保存版本字段",service.schema("huifupay",row.getLongValue("id"),merchant).getJSONArray("ENT").getJSONObject(0).getString("label"));
        schema.getJSONArray("ENT").getJSONObject(0).put("label","新版字段");schema.put("version","v3");service.repository().jdbc().update("UPDATE t_pay_interface_define SET applyment_params=?,applyment_version='v3' WHERE if_code='huifupay'",schema.toJSONString());
        assertEquals("v2",service.schema("huifupay",row.getLongValue("id"),merchant).getString("version"));
        assertEquals("v3",service.schema("huifupay",null,merchant).getString("version"));
        assertTrue(service.channels("APP2",merchant).get(0).getBooleanValue("available"));
        assertEquals(row.getLongValue("id"),service.channels("APP2",merchant).get(0).getLongValue("sourceId"));
        assertThrows(BizException.class,()->service.channels("OTHER",merchant));
        JSONObject filters=new JSONObject();filters.put("mchNo","M2");assertEquals(0L,service.list(merchant,1,filters).getLongValue("total"));
        filters.clear();filters.put("mchName","测试");filters.put("basicState","DRAFT");assertEquals(1L,service.list(manager,1,filters).getLongValue("total"));
        filters.put("basicState","APPROVED");assertEquals(0L,service.list(manager,1,filters).getLongValue("total"));
    }
    @Test void configuredFormsAreAuthoritativeButCannotChangeProtocolAndSavedSnapshotsStayFrozen() {
        JSONObject before=service.configuredTemplate("huifupay");
        assertNotNull(before.getJSONArray("WX_MERCHANT"));assertNotNull(before.getJSONObject("REALNAME"));
        JSONObject nested=before.getJSONArray("BUSINESS").stream().map(item->(JSONObject)item).filter(field->"wx_conf_list".equals(field.getString("name"))).findFirst().orElseThrow().getJSONObject("definition");
        nested.getJSONArray("fields").getJSONObject(0).put("label","配置中的支付场景");
        JSONObject validated=ApplymentDefinition.validate("huifupay",before.toJSONString(),"huifupay-form-test");
        service.repository().jdbc().update("UPDATE t_pay_interface_define SET applyment_params=?,applyment_version='huifupay-form-test' WHERE if_code='huifupay'",validated.toJSONString());
        JSONObject request=request("APP1");request.put("schemaVersion","huifupay-form-test");JSONObject row=service.save(null,request,manager);
        String frozen=service.schema("huifupay",row.getLongValue("id"),manager).toJSONString();assertTrue(frozen.contains("配置中的支付场景"));
        service.repository().jdbc().update("UPDATE t_pay_interface_define SET applyment_params='' WHERE if_code='huifupay'");
        assertThrows(BizException.class,()->service.schema("huifupay",null,manager));
        assertEquals(frozen,service.schema("huifupay",row.getLongValue("id"),manager).toJSONString());
        JSONObject broken=JSON.parseObject(validated.toJSONString());broken.getJSONArray("BUSINESS").getJSONObject(0).put("required",true);
        JSONObject weakened=broken;assertThrows(BizException.class,()->ApplymentDefinition.validate("huifupay",weakened.toJSONString(),"v3"));
        broken=JSON.parseObject(validated.toJSONString());broken.getJSONArray("ENT").getJSONObject(0).put("name","sys_id");
        JSONObject injected=broken;assertThrows(BizException.class,()->ApplymentDefinition.validate("huifupay",injected.toJSONString(),"v3"));
    }

    @Test void presentationSchemaCannotWeakenChannelContractOrInventAdapters() {
        JSONObject schema=service.configuredTemplate("huifupay");
        assertThrows(BizException.class,()->ApplymentDefinition.validate("wxpay",schema.toJSONString(),"v1"));
        JSONObject first=schema.getJSONArray("ENT").getJSONObject(0);first.put("group","分组测试");
        assertEquals("分组测试",ApplymentDefinition.validate("huifupay",schema.toJSONString(),"v1").getJSONArray("ENT").getJSONObject(0).getString("group"));
        first.put("required",!first.getBooleanValue("required"));assertThrows(BizException.class,()->ApplymentDefinition.validate("huifupay",schema.toJSONString(),"v1"));
        assertThrows(BizException.class,()->ApplymentDefinition.validate("huifupay","{}","v1"));
    }
    @Test void closedDefinitionBlocksNewApplicationsButPreservesHistory() {
        JSONObject row=service.save(null,request("APP1"),merchant);
        service.repository().jdbc().update("UPDATE t_pay_interface_define SET is_support_applyment=0 WHERE if_code='huifupay'");
        assertTrue(service.definitions().isEmpty());assertThrows(BizException.class,()->service.schema("huifupay",null,merchant));
        assertNotNull(service.schema("huifupay",row.getLongValue("id"),merchant));
        JSONObject req=request("APP2");assertThrows(BizException.class,()->service.save(null,req,merchant));
    }

    JSONObject reuseCommand(long sourceId,ApplymentActor actor) {return configs.reusePreview(sourceId,"APP2",actor);}
    @Test void reuseCreatesIndependentTargetRecordAndNeverCopiesOrSubmitsOnboarding() {
        JSONObject source=ready();long sourceId=source.getLongValue("id");
        JSONObject channel=service.channels("APP2",merchant).get(0);assertTrue(channel.getBooleanValue("canReuse"));assertTrue(channel.getBooleanValue("available"));assertNull(channel.get("existingId"));assertEquals("APP1",channel.getString("sourceAppId"));
        JSONObject linked=configs.reuse(sourceId,"APP2",reuseCommand(sourceId,merchant),merchant);long id=linked.getLongValue("id");assertNotEquals(sourceId,id);assertEquals(sourceId,linked.getLongValue("sourceApplymentId"));assertEquals("APP2",linked.getString("appId"));assertEquals("APP1",service.internal(sourceId).getString("appId"));assertEquals(source.getLongValue("version"),service.internal(sourceId).getLongValue("version"));
        assertEquals("SUCCESS",linked.getString("configState"));assertEquals("NOT_READY",service.internal(sourceId).getString("configState"));
        var cfg=service.repository().one("SELECT * FROM t_pay_interface_config WHERE info_type=3 AND info_id='APP2'");assertEquals(0,cfg.getIntValue("state"));assertEquals("HF-TEST",JSON.parseObject(cfg.getString("ifParams")).getString("huifuId"));
        assertNull(service.repository().one("SELECT * FROM t_pay_interface_config WHERE info_type=3 AND info_id='APP1'"));assertNull(service.internal(id).get("basicApplyNo"));assertNull(service.internal(id).get("busiApplyNo"));
        assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task",Integer.class));assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_revision WHERE applyment_id=?",Integer.class,id));assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_material WHERE applyment_id=?",Integer.class,id));assertEquals(id,service.repository().one("SELECT applyment_id FROM t_mch_applyment_outbox").getLongValue("applymentId"));
        assertEquals(id,service.channels("APP2",merchant).get(0).getLongValue("existingId"));assertEquals("CONTINUE",service.channels("APP2",merchant).get(0).getString("operation"));
    }
    @Test void targetAppListAndReadinessAreIndependentAndFollowSourceResult() {
        long sourceId=ready().getLongValue("id");long id=configs.reuse(sourceId,"APP2",reuseCommand(sourceId,merchant),merchant).getLongValue("id");
        JSONObject list=service.list(merchant,1,"APP2",null);assertEquals(1,list.getIntValue("total"));assertEquals(id,list.getJSONArray("records").getJSONObject(0).getLongValue("id"));
        service.repository().jdbc().update("UPDATE t_mch_applyment SET busi_state='REJECTED' WHERE id=?",sourceId);
        assertEquals("REJECTED",service.detail(id,merchant).getString("busiState"));assertEquals("REJECTED",service.list(merchant,1,"APP2",null).getJSONArray("records").getJSONObject(0).getString("busiState"));assertThrows(BizException.class,()->configs.sync(id,new JSONObject(),merchant));
    }
    @Test void otherAppUnknownResultDoesNotBlockIndependentDraftButCannotBeReused() {
        long sourceId=create().getLongValue("id");
        service.repository().jdbc().update("UPDATE t_mch_applyment SET basic_state='UNKNOWN' WHERE id=?",sourceId);
        JSONObject channel=service.channels("APP2",merchant).get(0);
        assertEquals("CREATE",channel.getString("operation"));assertTrue(channel.getBooleanValue("available"));
        assertFalse(channel.getBooleanValue("canReuse"));assertThrows(BizException.class,()->configs.reusePreview(sourceId,"APP2",merchant));
        JSONObject second=service.save(null,request("APP2"),merchant);
        assertEquals("APP2",second.getString("appId"));assertEquals("DRAFT",second.getString("basicState"));assertNull(second.get("sourceApplymentId"));
        assertEquals("UNKNOWN",service.internal(sourceId).getString("basicState"));
        assertThrows(BizException.class,()->service.save(null,request("APP1"),merchant));
        assertThrows(BizException.class,()->service.save(null,request("APP2"),merchant));
        assertEquals("CONTINUE",service.channels("APP1",merchant).get(0).getString("operation"));
    }
    @Test void readySourceAllowsEitherNewIndependentDraftOrReuse() {
        JSONObject source=ready();long id=source.getLongValue("id");
        JSONObject channel=service.channels("APP2",merchant).get(0);
        assertTrue(channel.getBooleanValue("available"));assertTrue(channel.getBooleanValue("canReuse"));
        JSONObject draft=service.save(null,request("APP2"),merchant);
        assertNull(draft.get("sourceApplymentId"));assertEquals("DRAFT",draft.getString("basicState"));
        assertEquals(source.getLongValue("version"),service.internal(id).getLongValue("version"));
        assertThrows(BizException.class,()->configs.reusePreview(id,"APP2",merchant));
        assertFalse(service.channels("APP2",merchant).get(0).getBooleanValue("available"));
    }
    @Test void sameAppConcurrentCreatesStillPreventDuplicateApplications() throws Exception {
        var executor=Executors.newFixedThreadPool(2);
        try {
            Callable<Boolean> create=()->{try{service.save(null,request("APP1"),merchant);return true;}catch(BizException e){return false;}};
            var futures=executor.invokeAll(List.of(create,create));
            assertEquals(1,futures.stream().filter(f->{try{return f.get();}catch(Exception e){throw new RuntimeException(e);}}).count());
        }finally{executor.shutdownNow();}
    }
    @Test void reuseRejectsCrossMerchantDisabledTargetAndBindingChains() {
        long sourceId=ready().getLongValue("id");assertThrows(BizException.class,()->configs.reusePreview(sourceId,"OTHER",manager));assertThrows(BizException.class,()->configs.reusePreview(sourceId,"OTHER",merchant));assertThrows(BizException.class,()->configs.reusePreview(sourceId,"APP1",manager));
        service.repository().jdbc().update("UPDATE t_mch_app SET state=0 WHERE app_id='APP2'");assertThrows(BizException.class,()->configs.reusePreview(sourceId,"APP2",merchant));service.repository().jdbc().update("UPDATE t_mch_app SET state=1 WHERE app_id='APP2'");
        long linked=configs.reuse(sourceId,"APP2",reuseCommand(sourceId,merchant),merchant).getLongValue("id");assertThrows(BizException.class,()->configs.reusePreview(linked,"APP1",manager));
    }
    @Test void reuseFencesStaleSourceAndTargetAndRequiresExplicitConflictConfirmation() {
        long sourceId=ready().getLongValue("id");JSONObject stale=reuseCommand(sourceId,manager);service.repository().jdbc().update("UPDATE t_mch_applyment SET version=version+1 WHERE id=?",sourceId);assertThrows(BizException.class,()->configs.reuse(sourceId,"APP2",stale,manager));
        JSONObject beforeTarget=reuseCommand(sourceId,manager);service.repository().jdbc().update("INSERT INTO t_pay_interface_config(info_type,info_id,if_code,if_params,if_rate,state) VALUES (3,'APP2','huifupay',?,0.007000,1)","{\"huifuId\":\"OTHER\",\"wxAppId\":\"wx-own-app\",\"terminalDeviceData\":\"own-terminal\"}");assertThrows(BizException.class,()->configs.reuse(sourceId,"APP2",beforeTarget,manager));
        JSONObject preview=reuseCommand(sourceId,manager);assertTrue(preview.getBooleanValue("conflict"));assertThrows(BizException.class,()->configs.reuse(sourceId,"APP2",preview,manager));preview.put("replaceConfirmed",true);assertThrows(BizException.class,()->configs.reuse(sourceId,"APP2",preview,merchant));
        assertEquals(1,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment",Integer.class));configs.reuse(sourceId,"APP2",preview,manager);
        JSONObject cfg=service.repository().one("SELECT * FROM t_pay_interface_config WHERE info_type=3 AND info_id='APP2'");JSONObject params=JSON.parseObject(cfg.getString("ifParams"));assertEquals("HF-TEST",params.getString("huifuId"));assertEquals("wx-own-app",params.getString("wxAppId"));assertEquals("own-terminal",params.getString("terminalDeviceData"));assertEquals("0.007000",cfg.getBigDecimal("ifRate").toPlainString());assertEquals(1,cfg.getIntValue("state"));
    }
    @Test void duplicateAndConcurrentReuseAreIdempotentWithoutDuplicateTasks() throws Exception {
        long sourceId=ready().getLongValue("id");JSONObject command=reuseCommand(sourceId,merchant);var executor=Executors.newFixedThreadPool(2);
        try {var futures=executor.invokeAll(List.<Callable<Long>>of(()->configs.reuse(sourceId,"APP2",command,merchant).getLongValue("id"),()->configs.reuse(sourceId,"APP2",command,merchant).getLongValue("id")));long id=futures.get(0).get();assertEquals(id,futures.get(1).get());assertEquals(id,configs.reuse(sourceId,"APP2",command,merchant).getLongValue("id"));}finally{executor.shutdownNow();}
        assertEquals(2,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment",Integer.class));assertEquals(1,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_outbox",Integer.class));assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_task",Integer.class));
    }
    @Test void boundRecordsCannotSubmitUploadEditOrStartIndependentRealNameAndQueryUsesSource() {
        long sourceId=ready().getLongValue("id");JSONObject linked=configs.reuse(sourceId,"APP2",reuseCommand(sourceId,merchant),merchant);long id=linked.getLongValue("id");
        assertThrows(BizException.class,()->service.form(id,merchant));assertThrows(BizException.class,()->service.schema("huifupay",id,merchant));assertThrows(BizException.class,()->service.save(id,request("APP2"),merchant));assertThrows(BizException.class,()->service.material(id,"F07",new byte[]{1},"image/png",merchant));assertThrows(BizException.class,()->realNames.load(id,merchant));assertThrows(BizException.class,()->service.enqueue(service.internal(id),"SUBMIT","invalid-bound-submit",new JSONObject()));
        JSONObject command=new JSONObject();command.put("version",linked.getLongValue("version"));for(String action:List.of("SUBMIT","OPEN","CLOSE","RECOVER"))assertThrows(BizException.class,()->service.command(id,action,command,manager));service.command(id,"QUERY",command,merchant);
        JSONObject task=service.repository().one("SELECT * FROM t_mch_applyment_task");assertEquals(sourceId,task.getLongValue("applymentId"));assertEquals("QUERY",task.getString("taskType"));assertEquals("APP2",service.internal(id).getString("appId"));
    }
    @Test void reuseRollsBackAtomicallyAndSourceIdentityDriftDoesNotOverwriteTarget() {
        long sourceId=ready().getLongValue("id");JSONObject command=reuseCommand(sourceId,merchant);
        assertThrows(IllegalStateException.class,()->new TransactionTemplate(tx).executeWithoutResult(status->{configs.reuse(sourceId,"APP2",command,merchant);throw new IllegalStateException("rollback");}));assertEquals(1,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment",Integer.class));assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_mch_applyment_app_binding",Integer.class));assertEquals(0,service.repository().jdbc().queryForObject("SELECT COUNT(*) FROM t_pay_interface_config WHERE info_type=3",Integer.class));
        long id=configs.reuse(sourceId,"APP2",reuseCommand(sourceId,merchant),merchant).getLongValue("id");service.repository().jdbc().update("UPDATE t_mch_applyment SET channel_mch_no='CHANGED' WHERE id=?",sourceId);assertTrue(service.detail(id,merchant).getBooleanValue("sourceChanged"));assertThrows(BizException.class,()->configs.sync(id,new JSONObject(),manager));assertEquals("HF-TEST",JSON.parseObject(service.repository().one("SELECT if_params FROM t_pay_interface_config WHERE info_type=3 AND info_id='APP2'").getString("ifParams")).getString("huifuId"));
    }
    @Test void closingUnsubmittedOriginalReleasesAccountSlotForNewApplication() {
        JSONObject row=create(),command=new JSONObject();command.put("version",row.getLongValue("version"));service.command(row.getLongValue("id"),"CLOSE",command,merchant);assertNull(service.internal(row.getLongValue("id")).get("activeSlot"));assertTrue(service.channels("APP2",merchant).get(0).getBooleanValue("available"));assertNotNull(service.save(null,request("APP2"),merchant));
    }

}
