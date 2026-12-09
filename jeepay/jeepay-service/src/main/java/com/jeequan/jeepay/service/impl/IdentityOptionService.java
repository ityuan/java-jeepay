package com.jeequan.jeepay.service.impl;

import com.alibaba.fastjson.JSONObject;
import com.jeequan.jeepay.core.exception.BizException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.*;

/** Minimal account lookup: never expose app secrets, channel parameters or contact details. */
@Service
public class IdentityOptionService {
    private final JdbcTemplate jdbc;
    public IdentityOptionService(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public JSONObject search(String kind,String search,String mchNo,String owner,boolean activeOnly,String exact,int pageNumber) {
        boolean app="application".equals(kind);
        if(!app&&!"merchant".equals(kind))throw new BizException("不支持的选择类型");
        if(owner!=null&&owner.isBlank())throw new BizException("商户身份无效");
        if(pageNumber<1||pageNumber>1000)throw new BizException("请选择有效页码");
        List<String> where=new ArrayList<>();List<Object> args=new ArrayList<>();
        if(owner!=null){where.add("m.mch_no=?");args.add(owner);}
        if(mchNo!=null&&!mchNo.isBlank()){where.add("m.mch_no=?");args.add(mchNo);}
        if(activeOnly){where.add("m.state=1");if(app)where.add("a.state=1");}
        String id=app?"a.app_id":"m.mch_no";
        if(exact!=null&&!exact.isBlank()){where.add(id+"=?");args.add(exact);}
        else if(search!=null&&!search.isBlank()) {
            String like="%"+search.substring(0,Math.min(128,search.length())).trim()+"%";
            where.add(app?"(a.app_id LIKE ? OR a.app_name LIKE ? OR m.mch_no LIKE ? OR m.mch_name LIKE ?)":"(m.mch_no LIKE ? OR m.mch_name LIKE ?)");
            for(int i=0;i<(app?4:2);i++)args.add(like);
        }
        String sql=app?"SELECT a.app_id AS option_id,a.app_name AS option_name,m.mch_no,m.mch_name,a.state FROM t_mch_app a JOIN t_mch_info m ON m.mch_no=a.mch_no":"SELECT m.mch_no AS option_id,m.mch_name AS option_name,m.mch_no,m.mch_name,m.state FROM t_mch_info m";
        if(!where.isEmpty())sql+=" WHERE "+String.join(" AND ",where);
        sql+=" ORDER BY "+id+" LIMIT 51 OFFSET ?";args.add((pageNumber-1)*50);
        var records=jdbc.query(sql,(rs,n)->{JSONObject row=new JSONObject();row.put("value",rs.getString("option_id"));row.put("mchNo",rs.getString("mch_no"));row.put("state",rs.getInt("state"));String label=rs.getString("option_name")+" · "+rs.getString("option_id");if(app)label+=" · "+rs.getString("mch_name");if(rs.getInt("state")==0)label+="（停用）";row.put("label",label);return row;},args.toArray());
        JSONObject result=new JSONObject();result.put("hasMore",records.size()>50);result.put("records",records.size()>50?records.subList(0,50):records);return result;
    }
}
