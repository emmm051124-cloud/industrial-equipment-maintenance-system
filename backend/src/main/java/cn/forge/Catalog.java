package cn.forge;

import static cn.forge.Problem.check;

import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class Catalog {
  final Store db;
  final Access a;

  Catalog(Store d, Access x) {
    db = d;
    a = x;
  }

  String table(String k) {
    return switch (k) {
      case "users" -> "sys_user";
      case "roles" -> "sys_role";
      case "assets" -> "equipment";
      default -> throw new Problem(404, "类型不存在");
    };
  }

  // 资源类型先经过白名单，再映射到不同操作需要的权限。
  int guard(String k, String op) {
    table(k);
    return a.need(
        k.equals("users") ? "user:manage" : k.equals("roles") ? "role:manage" : "asset:" + op);
  }

  Page list(String k, int p, int size, String q, Integer id) {
    guard(k, "read");
    String cols =
        switch (k) {
          case "users" ->
              "t.id,t.name,enabled,(select group_concat(s.name separator '、') from sys_user_role r join sys_role s on r.rid=s.id where r.uid=t.id) roles,(select group_concat(rid) from sys_user_role where uid=t.id)"
                  + " ids";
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

  @Transactional
  public int save(String k, Integer id, Form f) {
    int actor = guard(k, id == null ? "create" : "update");
    String t = table(k), name = f.name().trim();
    if (id != null) db.one("select id from " + t + " where id=? for update", id);
    if (k.equals("assets")) {
      check(
          f.category() != null && f.location() != null && !f.location().isBlank(),
          400,
          "请选择分类并填写位置");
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
    boolean user = k.equals("users");
    var ids = new LinkedHashSet<>(f.ids() == null ? List.<Integer>of() : f.ids());
    if (user) {
      check(
          !ids.isEmpty() && f.enabled() != null && (f.enabled() == 0 || f.enabled() == 1),
          400,
          "用户需要角色和有效状态");
      if (id != null && id == actor) check(f.enabled() == 1 && ids.contains(1), 409, "请保留自己的管理权限");
      if (id == null)
        id =
            db.create(
                "insert into sys_user(name,password,enabled) values(?,?,?)",
                name,
                a.hash(f.password()),
                f.enabled());
      else {
        db.exec("update sys_user set name=?,enabled=? where id=?", name, f.enabled(), id);
        if (f.password() != null && !f.password().isBlank())
          db.exec("update sys_user set password=? where id=?", a.hash(f.password()), id);
      }
    } else {
      if (id != null && id == 1) check(ids.containsAll(List.of(1, 2)), 409, "保留基础管理权限");
      if (id != null && id == 2)
        check(Collections.disjoint(ids, List.of(1, 2, 11, 18)), 409, "注册角色不可获得管理权限");
      if (id == null) id = db.create("insert into sys_role(name) values(?)", name);
      else db.exec("update sys_role set name=? where id=?", name, id);
    }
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
    return id;
  }

  @Transactional
  public void remove(String k, int id) {
    int actor = guard(k, "delete");
    if (k.equals("users")) {
      check(id != actor, 409, "不能删除当前账号");
      check(db.count("select count(*) from work_order where engineer=?", id) == 0, 409, "工程师仍关联工单");
      db.exec("delete from sys_user_role where uid=?", id);
    }
    if (k.equals("roles")) {
      check(id > 4, 409, "保留演示角色");
      db.exec("delete from sys_role_permission where rid=?", id);
    }
    check(db.exec("delete from " + table(k) + " where id=?", id) == 1, 404, "记录不存在");
  }

  Object options(String k) {
    return switch (k) {
      case "permissions" -> {
        a.need("role:manage");
        yield db.rows("select id,name from sys_permission");
      }
      case "roles" -> {
        a.need("user:manage");
        yield db.rows("select id,name from sys_role");
      }
      case "categories" -> {
        a.need("asset:read");
        yield db.rows("select id,name from equipment_category");
      }
      case "engineers" -> {
        a.need("order:assign");
        yield db.rows(
            "select distinct u.id,u.name from sys_user u join sys_user_role on uid=u.id join"
                + " sys_role_permission using(rid) join sys_permission p on p.id=pid where"
                + " enabled=1 and rid=3 and p.name='order:accept'");
      }
      default -> throw new Problem(404, "选项不存在");
    };
  }
}
