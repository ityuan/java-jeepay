package com.jeequan.jeepay.service.mapper.applyment;

import com.alibaba.fastjson.JSONObject;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.*;
import org.springframework.stereotype.Repository;
import java.sql.Statement;
import java.util.*;

/** 进件持久层；SQL 由服务固定构造，客户端不可传表名、列名或排序表达式。 */
@Repository
public class ApplymentRepository {
    private final JdbcTemplate jdbc;
    public ApplymentRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public JdbcTemplate jdbc() { return jdbc; }
    public List<JSONObject> rows(String sql, Object... args) {
        return jdbc.query(sql, (rs, n) -> {
            JSONObject row = new JSONObject(true);
            for (int i = 1; i <= rs.getMetaData().getColumnCount(); i++) {
                String[] parts = rs.getMetaData().getColumnLabel(i).toLowerCase(Locale.ROOT).split("_");
                StringBuilder name = new StringBuilder(parts[0]);
                for (int k = 1; k < parts.length; k++) name.append(Character.toUpperCase(parts[k].charAt(0))).append(parts[k].substring(1));
                row.put(name.toString(), rs.getObject(i));
            }
            return row;
        }, args);
    }
    public JSONObject one(String sql, Object... args) { var list = rows(sql, args); return list.isEmpty() ? null : list.get(0); }
    public long insert(String sql, Object... args) {
        KeyHolder holder = new GeneratedKeyHolder();
        jdbc.update(con -> {
            var ps = con.prepareStatement(sql, new String[]{"id"});
            for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
            return ps;
        }, holder);
        return Objects.requireNonNull(holder.getKey()).longValue();
    }
}
