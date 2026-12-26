package cn.forge;

import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
class AccountRepository {
  private final Store db;

  AccountRepository(Store db) {
    this.db = db;
  }

  boolean enabled(String id) {
    return db.count("select count(*) from sys_user where id=? and enabled=1", id) == 1;
  }

  Map<String, Object> credentials(String name) {
    var rows = db.rows("select id,password from sys_user where enabled=1 and name=?", name);
    return rows.isEmpty() ? null : rows.get(0);
  }

  int add(String name, String hash) {
    return db.create("insert into sys_user(name,password) values(?,?)", name, hash);
  }

  void bind(int uid, int role) {
    db.exec("insert into sys_user_role(uid,rid) values(?,?)", uid, role);
  }

  boolean has(int id, String perm) {
    return db.count(
            "select count(*) from sys_user_role u join sys_role_permission r on u.rid=r.rid join"
                + " sys_permission p on p.id=r.pid where u.uid=? and p.name=?",
            id,
            perm)
        > 0;
  }

  Profile profile(int i) {
    return new Profile(
        i,
        db.names("select name from sys_user where id=?", i).get(0),
        db.names("select name from sys_role join sys_user_role on id=rid where uid=?", i),
        db.names(
            "select distinct name from sys_permission join sys_role_permission on id=pid join"
                + " sys_user_role using(rid) where uid=?",
            i));
  }
}
