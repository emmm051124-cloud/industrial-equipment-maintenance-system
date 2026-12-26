package cn.forge;

import static cn.forge.Problem.check;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class Access {
  final Store db;
  final StringRedisTemplate redis;
  final HttpServletRequest req;
  final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

  Access(Store d, StringRedisTemplate r, HttpServletRequest q) {
    db = d;
    redis = r;
    req = q;
  }

  String hash(String pass) {
    check(
        pass != null
            && pass.matches("(?=.*[A-Za-z])(?=.*[0-9]).{6,64}")
            && pass.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 72,
        400,
        "密码至少6位，须含字母和数字，最多72字节");
    return encoder.encode(pass);
  }

  String key() {
    String h = req.getHeader("Authorization");
    check(h != null && h.startsWith("Bearer "), 401, "请先登录");
    return "forge:session:" + h.substring(7);
  }

  int uid() {
    String id = redis.opsForValue().get(key());
    check(
        id != null && db.count("select count(*) from sys_user where id=? and enabled=1", id) == 1,
        401,
        "请重新登录");
    return Integer.parseInt(id);
  }

  // 会话不缓存授权列表。下一次请求直接读取最新的角色授权。
  boolean has(int id, String perm) {
    return db.count(
            "select count(*) from sys_user_role u join sys_role_permission r on u.rid=r.rid join"
                + " sys_permission p on p.id=r.pid where u.uid=? and p.name=?",
            id,
            perm)
        > 0;
  }

  int need(String perm) {
    int id = uid();
    check(has(id, perm), 403, "缺少权限 " + perm);
    return id;
  }

  Profile me() {
    int i = uid();
    return new Profile(
        i,
        db.names("select name from sys_user where id=?", i).get(0),
        db.names("select name from sys_role join sys_user_role on id=rid where uid=?", i),
        db.names(
            "select distinct name from sys_permission join sys_role_permission on id=pid join"
                + " sys_user_role using(rid) where uid=?",
            i));
  }

  Map<String, String> login(Form f) {
    var users =
        db.rows("select id,password from sys_user where enabled=1 and name=?", f.name().trim());
    check(
        !users.isEmpty()
            && f.password() != null
            && encoder.matches(f.password(), users.get(0).get("password").toString()),
        401,
        "用户名或密码错误");
    String token = UUID.randomUUID().toString();
    redis
        .opsForValue()
        .set("forge:session:" + token, users.get(0).get("id").toString(), Duration.ofHours(2));
    return Map.of("token", token);
  }

  void logout() {
    uid();
    redis.delete(key());
  }

  @Transactional
  public int register(Form f) {
    int id =
        db.create(
            "insert into sys_user(name,password) values(?,?)", f.name().trim(), hash(f.password()));
    db.exec("insert into sys_user_role(uid,rid) values(?,2)", id);
    return id;
  }
}
