package com.jeequan.jeepay.pay.support;

import com.baomidou.mybatisplus.annotation.*;
import com.alibaba.fastjson.JSON;
import com.jeequan.jeepay.core.model.applyment.*;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import java.nio.file.*;
import java.lang.reflect.Modifier;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** 最终初始化结构覆盖实体、进件和客诉，无历史补丁依赖。真实 MySQL 空库另做整脚本验证。 */
class InitSqlSchemaTest {
    @Test void finalInitCreatesAllCurrentEntityTablesAndColumns()throws Exception{
        var source=new JdbcDataSource();source.setURL("jdbc:h2:mem:init_schema;MODE=MySQL;DB_CLOSE_DELAY=-1");
        var db=new JdbcTemplate(source);db.execute("DROP ALL OBJECTS");
        var definitions=InitSqlTestSupport.definitions();assertEquals(36,definitions.size());
        // MySQL 的索引名是表作用域；H2 的约束名是库作用域，测试时只调整命名。
        for(var entry:definitions.entrySet())db.execute(entry.getValue().replaceAll("(?i)\\b(UNIQUE KEY|KEY|INDEX)\\s+`?(\\w+)`?(?=\\s*\\()","$1 `"+entry.getKey()+"_$2`"));
        try(var paths=Files.list(Path.of("../jeepay-core/src/main/java/com/jeequan/jeepay/core/entity"))){
            for(Path path:paths.filter(p->p.toString().endsWith(".java")).toList()){
                String name=path.getFileName().toString().replace(".java","");Class<?> type=Class.forName("com.jeequan.jeepay.core.entity."+name);
                var annotation=type.getAnnotation(TableName.class);if(annotation==null)continue;
                String table=annotation.value();assertTrue(definitions.containsKey(table),name);
                var rowset=db.queryForRowSet("SELECT * FROM "+table+" WHERE 1=0");var metadata=rowset.getMetaData();Set<String> columns=new HashSet<>();
                for(int n=1;n<=metadata.getColumnCount();n++)columns.add(metadata.getColumnName(n).toLowerCase());
                for(var field:type.getDeclaredFields()){
                    if(Modifier.isStatic(field.getModifiers())||field.isSynthetic())continue;
                    var mapping=field.getAnnotation(TableField.class);if(mapping!=null&&!mapping.exist())continue;
                    var id=field.getAnnotation(TableId.class);
                    String column=mapping!=null&&!mapping.value().isBlank()?mapping.value():id!=null&&!id.value().isBlank()?id.value():field.getName().replaceAll("([a-z])([A-Z])","$1_$2").toLowerCase();
                    assertTrue(columns.contains(column),table+" 缺少实体字段 "+column);
                }
            }
        }
    }
    @Test void togglingComplaintDoesNotRequireANewFormVersion()throws Exception{
        String raw=Files.readString(Path.of("../docs/channel/huifupay/applyment-form.json"));
        var form=JSON.parseObject(raw);String version=form.getString("version");
        var normalized=ApplymentDefinition.validate("huifupay",raw,version);
        assertDoesNotThrow(()->ApplymentDefinition.validateUpdate("huifupay",form.toJSONString(),version,raw,version));
        assertDoesNotThrow(()->ApplymentDefinition.validateUpdate("huifupay",raw,version,normalized.toJSONString(),version));
        form.getJSONArray("ENT").getJSONObject(0).put("label","更新后的商户名称");
        assertThrows(com.jeequan.jeepay.core.exception.BizException.class,
                ()->ApplymentDefinition.validateUpdate("huifupay",form.toJSONString(),version,raw,version));
        assertDoesNotThrow(()->ApplymentDefinition.validateUpdate("huifupay",form.toJSONString(),"huifupay-form-v2",raw,version));
    }
    @Test void singleEntryHasNoMigrationStatementsAndPublishesTheCompleteForm()throws Exception{
        String sql=Files.readString(Path.of("../docs/sql/init.sql"));
        assertFalse(java.util.regex.Pattern.compile("(?im)^\\s*(ALTER|DROP|PREPARE|EXECUTE|UPDATE|DELETE)\\b").matcher(sql).find());
        assertFalse(sql.contains("channel_account_slot"));
        try(var files=Files.list(Path.of("../docs/sql"))){assertEquals(List.of("init.sql"),files.filter(p->p.toString().endsWith(".sql")).map(p->p.getFileName().toString()).sorted().toList());}
        String raw=Files.readString(Path.of("../docs/channel/huifupay/applyment-form.json"));var form=JSON.parseObject(raw);
        var validated=ApplymentDefinition.validate("huifupay",raw,form.getString("version"));
        assertEquals(HuifupayApplymentSchema.VERSION,validated.getString("version"));
        assertNotNull(validated.getJSONObject("REALNAME"));assertNotNull(validated.getJSONArray("WX_MERCHANT"));
        assertTrue(sql.contains(raw.trim().replace("\\","\\\\").replace("'","''")),"初始化应内置当前完整表单");
    }
    @Test void refundChannelReferenceSupportsHuifuUpTo128Characters() throws Exception {
        String ddl=InitSqlTestSupport.definitions().get("t_refund_order");
        assertTrue(java.util.regex.Pattern.compile("`?channel_order_no`?\\s+VARCHAR\\(128\\)",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(ddl).find());
    }

}
