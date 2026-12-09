package com.jeequan.jeepay.pay.applyment;

import com.jeequan.jeepay.service.impl.IdentityOptionService;
import com.jeequan.jeepay.core.exception.BizException;
import com.alibaba.fastjson.*;
import org.h2.jdbcx.JdbcDataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

class IdentityOptionServiceTest {
    JdbcTemplate jdbc;IdentityOptionService service;
    @BeforeEach void setup(){var ds=new JdbcDataSource();ds.setURL("jdbc:h2:mem:identity-options;MODE=MySQL;DB_CLOSE_DELAY=-1");jdbc=new JdbcTemplate(ds);jdbc.execute("DROP ALL OBJECTS");jdbc.execute("CREATE TABLE t_mch_info(mch_no VARCHAR(64),mch_name VARCHAR(64),state INT,contact_secret VARCHAR(64))");jdbc.execute("CREATE TABLE t_mch_app(app_id VARCHAR(64),app_name VARCHAR(64),mch_no VARCHAR(64),state INT,app_secret VARCHAR(64))");jdbc.update("INSERT INTO t_mch_info VALUES ('M1','第一商户',1,'private-contact'),('M2','第二商户',1,'private-contact')");jdbc.update("INSERT INTO t_mch_app VALUES ('A1','门店收款','M1',1,'private-key'),('A2','停用应用','M1',0,'private-key'),('OTHER','其他应用','M2',1,'private-key')");service=new IdentityOptionService(jdbc);}
    @Test void lookupIsMinimalSearchableAndPreservesHistoricalDisabledApps(){var rows=service.search("application","门店",null,null,false,null,1).getJSONArray("records");assertEquals(1,rows.size());assertEquals("A1",rows.getJSONObject(0).getString("value"));assertFalse(rows.toJSONString().contains("private"));assertFalse(rows.getJSONObject(0).containsKey("appSecret"));assertEquals(2,service.search("application","","M1",null,false,null,1).getJSONArray("records").size());assertEquals(1,service.search("application","","M1",null,true,null,1).getJSONArray("records").size());assertTrue(service.search("application","",null,"M1",false,"A2",1).toJSONString().contains("停用"));}
    @Test void merchantScopeCannotBeBypassedThroughSearchFilterOrExactLookup(){assertEquals(0,service.search("application","",null,"M1",false,"OTHER",1).getJSONArray("records").size());assertEquals(0,service.search("application","","M2","M1",false,null,1).getJSONArray("records").size());assertEquals(1,service.search("merchant","",null,"M1",false,null,1).getJSONArray("records").size());assertEquals(0,service.search("merchant","M1' OR '1'='1",null,null,false,null,1).getJSONArray("records").size());assertThrows(BizException.class,()->service.search("application","",null,"",false,null,1));}
    @Test void optionsArePagedAndUseValidatedQueryTypes(){for(int i=0;i<55;i++)jdbc.update("INSERT INTO t_mch_app VALUES (?,?,'M1',1,'private-key')","B"+String.format("%03d",i),"分页应用");JSONObject first=service.search("application","分页",null,"M1",false,null,1),second=service.search("application","分页",null,"M1",false,null,2);assertEquals(50,first.getJSONArray("records").size());assertTrue(first.getBooleanValue("hasMore"));assertEquals(5,second.getJSONArray("records").size());assertFalse(second.getBooleanValue("hasMore"));assertThrows(BizException.class,()->service.search("table_name","",null,null,false,null,1));assertThrows(BizException.class,()->service.search("merchant","",null,null,false,null,0));}
}
