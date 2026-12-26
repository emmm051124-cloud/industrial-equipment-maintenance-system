package cn.forge;
import java.util.*;
import org.springframework.stereotype.Repository;
import org.springframework.jdbc.core.*;
import org.springframework.jdbc.support.*;
import java.sql.Statement;
import static cn.forge.Problem.check;

@Repository
class Store {
 private final JdbcTemplate jdbc;
 Store(JdbcTemplate j){jdbc=j;}
 int exec(String sql,Object... args){return jdbc.update(sql,args);}
 int create(String sql,Object... args){
  var keys=new GeneratedKeyHolder();
  jdbc.update(c->{var p=c.prepareStatement(sql,Statement.RETURN_GENERATED_KEYS);
    for(int i=0;i<args.length;i++)p.setObject(i+1,args[i]);return p;},keys);
  return keys.getKey().intValue();
 }
 List<Map<String,Object>> rows(String sql,Object... args){return jdbc.queryForList(sql,args);}
 Map<String,Object> one(String sql,Object... args){
  var list=rows(sql,args);check(!list.isEmpty(),404,"记录不存在");return list.get(0);
 }
 int count(String sql,Object... args){return jdbc.queryForObject(sql,Integer.class,args);}
 List<String> names(String sql,Object... args){return jdbc.queryForList(sql,String.class,args);}
 Page page(String fields,String from,int page,int size,Object...args){
  check(page>0&&page<100000&&size>0&&size<=100,400,"分页范围错误");
  return new Page(rows("select "+fields+from+" order by 1 desc limit "+size+" offset "+((page-1)*size),args),count("select count(*)"+from,args));
 }
}
