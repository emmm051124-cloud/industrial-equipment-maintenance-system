package cn.forge;

import static cn.forge.Problem.check;

import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class Catalog {
  final CatalogRepository db;
  final Access a;

  Catalog(CatalogRepository d, Access x) {
    db = d;
    a = x;
  }

  // 资源类型先经过白名单，再映射到不同操作需要的权限。
  int guard(String k, String op) {
    db.table(k);
    return a.need(
        k.equals("users") ? "user:manage" : k.equals("roles") ? "role:manage" : "asset:" + op);
  }

  Page list(String k, int p, int size, String q, Integer id) {
    guard(k, "read");
    return db.list(k, p, size, q, id);
  }

  @Transactional
  public int save(String k, Integer id, Form f) {
    int actor = guard(k, id == null ? "create" : "update");
    String name = f.name().trim();
    if (id != null) db.lock(k, id);
    if (k.equals("assets")) {
      check(
          f.category() != null && f.location() != null && !f.location().isBlank(),
          400,
          "请选择分类并填写位置");
      return db.asset(id, name, f);
    }
    boolean user = k.equals("users");
    var ids = new LinkedHashSet<>(f.ids() == null ? List.<Integer>of() : f.ids());
    if (user) {
      check(
          !ids.isEmpty() && f.enabled() != null && (f.enabled() == 0 || f.enabled() == 1),
          400,
          "用户需要角色和有效状态");
      if (id != null && id == actor) check(f.enabled() == 1 && ids.contains(1), 409, "请保留自己的管理权限");
      String hash =
          id == null || f.password() != null && !f.password().isBlank()
              ? a.hash(f.password())
              : null;
      id = db.user(id, name, f.enabled(), hash);
    } else {
      if (id != null && id == 1) check(ids.containsAll(List.of(1, 2)), 409, "保留基础管理权限");
      if (id != null && id == 2)
        check(Collections.disjoint(ids, List.of(1, 2, 11, 18)), 409, "注册角色不可获得管理权限");

      id = db.role(id, name);
    }
    db.bind(user, id, ids);
    return id;
  }

  @Transactional
  public void remove(String k, int id) {
    int actor = guard(k, "delete");
    if (k.equals("users")) {
      check(id != actor, 409, "不能删除当前账号");
      check(!db.assigned(id), 409, "工程师仍关联工单");
    }
    if (k.equals("roles")) check(id > 4, 409, "保留演示角色");
    check(db.remove(k, id) == 1, 404, "记录不存在");
  }

  Object options(String k) {
    a.need(
        switch (k) {
          case "permissions" -> "role:manage";
          case "roles" -> "user:manage";
          case "categories" -> "asset:read";
          case "engineers" -> "order:assign";
          default -> throw new Problem(404, "选项不存在");
        });
    return db.options(k);
  }
}
