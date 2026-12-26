package cn.forge;

import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
class CatalogRepository {
  private final Store db;

  CatalogRepository(Store db) {
    this.db = db;
  }

  String table(String k) {
    return switch (k) {
      case "users" -> "sys_user";
      case "roles" -> "sys_role";
      case "assets" -> "equipment";
      default -> throw new Problem(404, "类型不存在");
    };
  }

  Page list(String k, int p, int size, String q, Integer id) {

    String cols =
        switch (k) {
          case "users" ->
              "t.id,t.name,enabled,(select group_concat(s.name separator '、') from sys_user_role r"
                  + " join sys_role s on r.rid=s.id where r.uid=t.id) roles,(select"
                  + " group_concat(rid) from sys_user_role where uid=t.id) ids";
          case "roles" ->
              "t.id,t.name,(select group_concat(pid) from sys_role_permission where rid=t.id) ids";
          default ->
              "t.id,t.name,location,category_id category,(select name from equipment_category where"
                  + " id=t.category_id) kind";
        };
    return db.page(
        cols,
        " from " + table(k) + " t where t.name like ?" + (id == null ? "" : " and t.id=" + id),
        p,
        size,
        "%" + q + "%");
  }

  void lock(String k, int id) {
    db.one("select id from " + table(k) + " where id=? for update", id);
  }

  int asset(Integer id, String name, Form f) {
    if (id == null)
      return db.create(
          "insert into equipment(name,location,category_id) values(?,?,?)",
          name,
          f.location(),
          f.category());
    db.exec(
        "update equipment set name=?,location=?,category_id=? where id=?",
        name,
        f.location(),
        f.category(),
        id);
    return id;
  }

  int user(Integer id, String name, Integer enabled, String hash) {
    if (id == null)
      return db.create(
          "insert into sys_user(name,password,enabled) values(?,?,?)", name, hash, enabled);
    db.exec("update sys_user set name=?,enabled=? where id=?", name, enabled, id);
    if (hash != null) db.exec("update sys_user set password=? where id=?", hash, id);
    return id;
  }

  int role(Integer id, String name) {
    if (id == null) return db.create("insert into sys_role(name) values(?)", name);
    db.exec("update sys_role set name=? where id=?", name, id);
    return id;
  }

  void bind(boolean user, int id, Set<Integer> ids) {
    db.exec(
        user
            ? "delete from sys_user_role where uid=?"
            : "delete from sys_role_permission where rid=?",
        id);
    for (int item : ids)
      db.exec(
          user
              ? "insert into sys_user_role(uid,rid) values(?,?)"
              : "insert into sys_role_permission(rid,pid) values(?,?)",
          id,
          item);
  }

  boolean assigned(int id) {
    return db.count("select count(*) from work_order where engineer=?", id) > 0;
  }

  int remove(String k, int id) {
    if (k.equals("users")) db.exec("delete from sys_user_role where uid=?", id);
    if (k.equals("roles")) db.exec("delete from sys_role_permission where rid=?", id);
    return db.exec("delete from " + table(k) + " where id=?", id);
  }

  Object options(String k) {
    return switch (k) {
      case "permissions" -> {
        yield db.rows("select id,name from sys_permission");
      }
      case "roles" -> {
        yield db.rows("select id,name from sys_role");
      }
      case "categories" -> {
        yield db.rows("select id,name from equipment_category");
      }
      case "engineers" -> {
        yield db.rows(
            "select distinct u.id,u.name from sys_user u join sys_user_role on uid=u.id join"
                + " sys_role_permission using(rid) join sys_permission p on p.id=pid where"
                + " enabled=1 and rid=3 and p.name='order:accept'");
      }
      default -> throw new Problem(404, "选项不存在");
    };
  }
}
