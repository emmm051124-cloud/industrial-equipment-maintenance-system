package cn.forge;

import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
class OrderRepository {
  private final Store db;

  OrderRepository(Store db) {
    this.db = db;
  }

  static final String FROM =
      " from work_order w join fault_report f on f.id=w.report_id join equipment e on"
          + " e.id=f.equipment_id join sys_user u on u.id=f.owner left join sys_user m on"
          + " m.id=w.engineer ";
  static final String COL =
      "w.id,w.status,w.engineer,w.created_at,w.due_at,f.owner,f.detail,f.equipment_id"
          + " equipment,e.name asset,u.name reporter,m.name technician,(w.due_at<now() and"
          + " w.status<>'已完成') late";

  Page page(String scope, String q, String status, int p, int size, Integer asset, boolean late) {

    String where =
        "where " + scope + " and concat(e.name,' ',f.detail,' ',u.name) like ? and w.status like ?";
    if (asset != null) where += " and e.id=" + asset;
    if (late) where += " and w.due_at<now() and w.status<>'已完成'";
    return db.page(COL, FROM + where, p, size, "%" + q + "%", status.isEmpty() ? "%" : status);
  }

  Object detail(int id, String scope) {

    var row = db.one("select " + COL + ",f.photo" + FROM + "where w.id=?", id);
    row.put(
        "logs",
        db.rows("select * from (" + LOG_VIEW + ") history where order_id=? order by id", id));
    return row;
  }

  Object board(String scope) {

    String f = FROM + "where " + scope;
    return Map.of(
        "states",
        db.rows("select w.status name,count(*) n" + f + " group by w.status"),
        "kinds",
        db.rows(
            "select c.name,count(*) n"
                + FROM
                + " join equipment_category c on c.id=e.category_id where "
                + scope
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

  boolean visible(int id, String scope) {
    return db.count("select count(*)" + FROM + "where w.id=? and " + scope, id) > 0;
  }

  String scope(int i, boolean all, boolean engineer) {
    if (all) return "1=1";
    return "(f.owner=" + i + (engineer ? " or w.engineer=" + i : "") + ")";
  }

  int add(int i, Report f, String photo) {
    int rid =
        db.create(
            "insert into fault_report(owner,equipment_id,detail,photo) values(?,?,?,?)",
            i,
            f.equipment(),
            f.detail(),
            photo);
    return db.create(
        "insert into work_order(report_id,status,due_at) values(?,'待派单',now()+interval 24"
            + " hour)",
        rid);
  }

  void edit(Object report, Report f, String photo) {
    db.exec(
        "update fault_report set equipment_id=?,detail=?,photo=? where id=?",
        f.equipment(),
        f.detail(),
        photo,
        report);
  }

  void delete(int id, Object report) {
    db.exec("delete from operation_log where order_id=?", id);
    db.exec("delete from work_order where id=?", id);
    db.exec("delete from fault_report where id=?", report);
  }

  boolean engineer(Object tech) {
    return db.count(
            "select count(*) from sys_user u join sys_user_role ur on ur.uid=u.id where u.enabled=1"
                + " and ur.rid=3 and u.id=?",
            tech)
        > 0;
  }

  String name(Object tech) {
    return db.names("select name from sys_user where id=?", tech).get(0);
  }

  void record(String table, int id, int i, String note) {
    db.exec("insert into " + table + "(order_id,actor,note) values(?,?,?)", id, i, note);
  }

  void change(String status, Object tech, int id) {
    db.exec("update work_order set status=?,engineer=? where id=?", status, tech, id);
  }

  // 旧记录只在读取时转换，保留原始数据。角色列展示当前角色。
  static final String LOG_VIEW =
      """
      select l.id,l.order_id,e.name asset,u.name,l.created_at,
        (select group_concat(sr.name order by sr.id separator '、')
         from sys_user_role ur join sys_role sr on sr.id=ur.rid where ur.uid=l.actor) roles,
        case
         when l.note like '待派单 → 待接单 工程师 #%' then
           concat('派给维修工程师 ',coalesce(worker.name,'（账号已移除）'),'，等待接单')
         when l.note like '待接单 → 维修中%' then '已接单，开始维修'
         when l.note like '维修中 → 待验收%' then replace(l.note,'维修中 → 待验收','提交维修结果，等待主管验收。')
         when l.note like '待验收 → 维修中%' then replace(l.note,'待验收 → 维修中','验收未通过，退回返修。返修原因：')
         when l.note like '待验收 → 待评价%' then replace(l.note,'待验收 → 待评价','验收通过，等待报修人评价。验收意见：')
         when l.note like '待评价 → 已完成%' then replace(l.note,'待评价 → 已完成','提交评价，工单已完成。评价：')
         when l.note='提交报修' then '提交设备故障报修，等待派单'
         when l.note='修改报修' then '更新了故障报修信息'
         else l.note end note
      from operation_log l join sys_user u on u.id=l.actor
      join work_order w on w.id=l.order_id join fault_report f on f.id=w.report_id
      join equipment e on e.id=f.equipment_id
      left join sys_user worker on l.note=concat('待派单 → 待接单 工程师 #',worker.id)
      """;

  Page logs(int p, int size, String q) {

    String term = q.trim();
    String from = " from (" + LOG_VIEW + ") history ";
    if (term.matches("(?i)(GD|#)?[0-9]{1,10}"))
      return db.page(
          "*", from + "where order_id=?", p, size, Long.parseLong(term.replaceAll("[^0-9]", "")));
    return db.page(
        "*", from + "where concat_ws(' ',asset,name,roles,note) like ?", p, size, "%" + term + "%");
  }
}
