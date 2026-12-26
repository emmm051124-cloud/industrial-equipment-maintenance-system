package cn.forge;

import static cn.forge.Problem.check;

import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class Orders {
  final Store db;
  final Access a;

  Orders(Store d, Access x) {
    db = d;
    a = x;
  }

  static final String FROM =
      " from work_order w join fault_report f on f.id=w.report_id join equipment e on"
          + " e.id=f.equipment_id join sys_user u on u.id=f.owner left join sys_user m on"
          + " m.id=w.engineer ";
  static final String COL =
      "w.id,w.status,w.engineer,w.created_at,w.due_at,f.owner,f.detail,f.equipment_id"
          + " equipment,e.name asset,u.name reporter,m.name technician,(w.due_at<now() and"
          + " w.status<>'已完成') late";

  // 列表、详情与统计共用同一可见范围，避免统计泄露其他班组的数据。
  String scope(int i) {
    if (a.has(i, "order:all")) return "1=1";
    return "(f.owner=" + i + (a.has(i, "order:accept") ? " or w.engineer=" + i : "") + ")";
  }

  Page page(String q, String status, int p, int size, Integer asset, boolean late) {
    int i = a.need("order:read");
    String where =
        "where "
            + scope(i)
            + " and concat(e.name,' ',f.detail,' ',u.name) like ? and w.status like ?";
    if (asset != null) where += " and e.id=" + asset;
    if (late) where += " and w.due_at<now() and w.status<>'已完成'";
    return db.page(COL, FROM + where, p, size, "%" + q + "%", status.isEmpty() ? "%" : status);
  }

  Object detail(int id) {
    int i = a.need("order:read");
    var row = db.one("select " + COL + ",f.photo" + FROM + "where w.id=?", id);
    check(
        db.count("select count(*)" + FROM + "where w.id=? and " + scope(i), id) > 0,
        403,
        "不可查看他人工单");
    row.put(
        "logs",
        db.rows(
            "select l.created_at,u.name,l.note from operation_log l join sys_user u on u.id=l.actor"
                + " where order_id=? order by l.id",
            id));
    return row;
  }

  Object board() {
    int i = a.need("order:read");
    String f = FROM + "where " + scope(i);
    return Map.of(
        "states",
        db.rows("select w.status name,count(*) n" + f + " group by w.status"),
        "kinds",
        db.rows(
            "select c.name,count(*) n"
                + FROM
                + " join equipment_category c on c.id=e.category_id where "
                + scope(i)
                + " group by c.id order by n desc"),
        "days",
        db.rows(
            "select datediff(curdate(),w.created_at) dayno,count(*) n"
                + f
                + " and datediff(curdate(),w.created_at)<7 group by dayno"),
        "late",
        db.count("select count(*)" + f + " and w.due_at<now() and w.status<>'已完成'"),
        "assets",
        db.count("select count(*) from equipment"),
        "months",
        db.rows(
            "select period_diff(date_format(now(),'%Y%m'),date_format(w.created_at,'%Y%m'))"
                + " dayno,count(*) n"
                + f
                + " group by dayno"),
        "active",
        db.count("select count(distinct e.id)" + f + " and w.status<>'已完成'"));
  }

  void log(int id, int i, String msg) {
    db.exec("insert into operation_log(order_id,actor,note) values(?,?,?)", id, i, msg);
  }

  // 在事务中先锁行再判断状态，串行化同一张工单上的并发处理。
  Map<String, Object> lock(int id) {
    return db.one(
        "select w.status,w.engineer,f.owner,f.id report_id" + FROM + "where w.id=? for update", id);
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
      int rid =
          db.create(
              "insert into fault_report(owner,equipment_id,detail,photo) values(?,?,?,?)",
              i,
              f.equipment(),
              f.detail(),
              photo);
      id =
          db.create(
              "insert into work_order(report_id,status,due_at) values(?,'待派单',now()+interval 24"
                  + " hour)",
              rid);
      log(id, i, "提交报修");
    } else {
      var r = lock(id);
      own(r, i);
      db.exec(
          "update fault_report set equipment_id=?,detail=?,photo=? where id=?",
          f.equipment(),
          f.detail(),
          photo,
          r.get("report_id"));
      log(id, i, "修改报修");
    }
    return id;
  }

  @Transactional
  public void delete(int id) {
    int i = a.need("order:delete");
    var r = lock(id);
    own(r, i);
    db.exec("delete from operation_log where order_id=?", id);
    db.exec("delete from work_order where id=?", id);
    db.exec("delete from fault_report where id=?", r.get("report_id"));
  }

  @Transactional
  public void step(int id, String action, Step f) {
    int i = a.need("order:" + (action.equals("reject") ? "inspect" : action));
    var r = lock(id);
    Object tech = r.get("engineer");
    String from, to, table = null;
    switch (action) {
      case "assign" -> {
        from = "待派单";
        to = "待接单";
        tech = f.engineer();
        check(
            tech != null
                && a.has((int) tech, "order:accept")
                && db.count("select count(*) from sys_user where enabled=1 and id=?", tech) > 0,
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
      db.exec(
          "insert into " + table + "(order_id,actor,note) values(?,?,?)", id, i, to + " " + note);
    }
    db.exec("update work_order set status=?,engineer=? where id=?", to, tech, id);
    log(id, i, from + " → " + to + " " + (action.equals("assign") ? "工程师 #" + tech : note));
  }

  Page logs(int p, int size, String q) {
    a.need("log:read");
    return db.page(
        "l.id,l.order_id,u.name,l.note,l.created_at",
        " from operation_log l join sys_user u on l.actor=u.id where l.note like ?",
        p,
        size,
        "%" + q + "%");
  }
}
