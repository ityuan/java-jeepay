package com.jeequan.jeepay.pay.support;

import org.springframework.jdbc.core.JdbcTemplate;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/** 集成测试与部署只使用同一份最终初始化结构，不在测试中重放历史补丁。 */
public final class InitSqlTestSupport {
    private InitSqlTestSupport() {}
    public static Map<String,String> definitions() throws Exception {
        String init=Files.readString(Path.of("../docs/sql/init.sql"));
        Matcher matcher=Pattern.compile("CREATE TABLE\\s+`?(\\w+)`?\\s*\\(.*?\\)\\s*ENGINE\\s*=\\s*InnoDB[^;]*;",Pattern.DOTALL|Pattern.CASE_INSENSITIVE).matcher(init);
        Map<String,String> result=new LinkedHashMap<>();
        while(matcher.find())if(result.put(matcher.group(1),matcher.group())!=null)throw new IllegalStateException("重复定义表："+matcher.group(1));
        return result;
    }
    public static void create(JdbcTemplate db,String... names)throws Exception{
        Map<String,String> definitions=definitions();
        for(String name:names){String sql=definitions.get(name);if(sql==null)throw new IllegalArgumentException("初始化缺少表："+name);db.execute(sql);}
    }
}
