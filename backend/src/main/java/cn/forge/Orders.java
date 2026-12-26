package cn.forge;

import static cn.forge.Problem.check;

import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class Orders {
  final OrderRepository db;
  final Access a;

  Orders(OrderRepository d, Access x) {
    db = d;
    a = x;
  }

  String scope() {
    int i = a.need("order:read");
    return db.scope(i, a.has(i, "order:all"), a.has(i, "order:accept"));
  }

  Page page(String q, String status, int p, int size, Integer asset, boolean late) {
    return db.page(scope(), q, status, p, size, asset, late);
  }

  Page export(int page) {
    a.need("order:export");
    return page("", "", page, 100, null, false);
  }

  Object board() {
    return db.board(scope());
  }

  Object detail(int id) {
    String scope = scope();
    check(db.visible(id, scope), 403, "不可查看他人工单");
    return db.detail(id, scope);
  }

  Page logs(int p, int size, String q) {
    a.need("log:read");
    return db.logs(p, size, q);
  }

  void own(Map<String, Object> r, int i) {
    check(r.get("owner").equals(i), 403, "只能操作本人报修");
    check(r.get("status").equals("待派单"), 409, "已派单，不能修改或删除");
  }

  @Transactional
  public int save(Integer id, Report f) {
    int i = a.need(id == null ? "order:create" : "order:update");
    String photo = f.photo();
    check(
        photo == null
            || photo.length() < 1400000
                && (photo.startsWith("data:image/jpeg;base64,")
                    || photo.startsWith("data:image/png;base64,")),
        400,
        "仅允许小于1MB的PNG或JPG");
    if (id == null) {
      id = db.add(i, f, photo);
      db.log(id, i, "提交报修");
    } else {
      var r = db.lock(id);
      own(r, i);
      db.edit(r.get("report_id"), f, photo);
      db.log(id, i, "修改报修");
    }
    return id;
  }

  @Transactional
  public void delete(int id) {
    int i = a.need("order:delete");
    var r = db.lock(id);
    own(r, i);
    db.delete(id, r.get("report_id"));
  }

  @Transactional
  public void step(int id, String action, Step f) {
    int i = a.need("order:" + (action.equals("reject") ? "inspect" : action));
    var r = db.lock(id);
    Object tech = r.get("engineer");
    String from, to, table = null;
    switch (action) {
      case "assign" -> {
        from = "待派单";
        to = "待接单";
        tech = f.engineer();
        check(
            tech != null && a.has((int) tech, "order:accept") && db.engineer(tech),
            400,
            "请选择有效工程师");
      }
      case "accept" -> {
        from = "待接单";
        to = "维修中";
      }
      case "finish" -> {
        from = "维修中";
        to = "待验收";
        table = "repair_record";
      }
      case "inspect", "reject" -> {
        from = "待验收";
        to = action.equals("inspect") ? "待评价" : "维修中";
        table = "inspection_record";
      }
      case "rate" -> {
        from = "待评价";
        to = "已完成";
        table = "repair_evaluation";
        check(r.get("owner").equals(i), 403, "仅报修人可评价");
      }
      default -> throw new Problem(400, "不支持的操作");
    }
    check(from.equals(r.get("status")), 409, "当前状态不能执行该操作");
    if (action.equals("accept") || action.equals("finish"))
      check(Objects.equals(tech, i), 403, "仅被指派人可处理");
    String note = f.note() == null ? "" : f.note().trim();
    if (table != null) {
      check(!note.isEmpty(), 400, "请填写处理意见");
      db.record(table, id, i, to + " " + note);
    }
    db.change(to, tech, id);
    String event =
        switch (action) {
          case "assign" -> "派给维修工程师 " + db.name(tech) + "，等待接单";
          case "accept" -> "已接单，开始维修";
          case "finish" -> "提交维修结果，等待主管验收\n" + note;
          case "inspect" -> "验收通过，等待报修人评价。验收意见：" + note;
          case "reject" -> "验收未通过，退回返修。返修原因：" + note;
          case "rate" -> "提交评价，工单已完成。评价：" + note;
          default -> throw new Problem(400, "未知操作");
        };
    db.log(id, i, event);
  }
}
