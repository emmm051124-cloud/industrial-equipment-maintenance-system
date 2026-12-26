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
  final AccountRepository db;
  final StringRedisTemplate redis;
  final HttpServletRequest req;
  final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

  Access(AccountRepository d, StringRedisTemplate r, HttpServletRequest q) {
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
    check(id != null && db.enabled(id), 401, "请重新登录");
    return Integer.parseInt(id);
  }

  // 会话不缓存授权列表。下一次请求直接读取最新的角色授权。
  boolean has(int id, String perm) {
    return db.has(id, perm);
  }

  int need(String perm) {
    int id = uid();
    check(has(id, perm), 403, "缺少权限 " + perm);
    return id;
  }

  Profile me() {
    return db.profile(uid());
  }

  Map<String, String> login(Form f) {
    var user = db.credentials(f.name().trim());
    check(
        user != null
            && f.password() != null
            && encoder.matches(f.password(), user.get("password").toString()),
        401,
        "用户名或密码错误");
    String token = UUID.randomUUID().toString();
    redis
        .opsForValue()
        .set("forge:session:" + token, user.get("id").toString(), Duration.ofHours(2));
    return Map.of("token", token);
  }

  void logout() {
    uid();
    redis.delete(key());
  }

  @Transactional
  public int register(Form f) {
    int id = db.add(f.name().trim(), hash(f.password()));
    db.bind(id, 2);
    return id;
  }
}
