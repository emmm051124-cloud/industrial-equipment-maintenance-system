package cn.forge;

import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.*;
import org.springframework.dao.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.config.annotation.*;

@SpringBootApplication
public class Forge implements WebMvcConfigurer {
  public static void main(String[] args) {
    SpringApplication.run(Forge.class, args);
  }

  public void addCorsMappings(CorsRegistry r) {
    r.addMapping("/api/**")
        .allowedOrigins("http://127.0.0.1:18101", "http://localhost:18101")
        .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS");
  }
}

record Result(int code, String message, Object data) {
  static Result ok(Object v) {
    return new Result(200, "成功", v);
  }
}

record Form(
    @NotBlank @Size(max = 64) String name,
    String password,
    List<Integer> ids,
    Integer enabled,
    String location,
    Integer category) {}

record Report(@NotNull Integer equipment, @NotBlank @Size(max = 480) String detail, String photo) {}

record Step(Integer engineer, @Size(max = 430) String note) {}

record Page(Object rows, int total) {}

record Profile(int id, String name, List<String> roles, List<String> permissions) {}

class Problem extends RuntimeException {
  int code;

  Problem(int c, String s) {
    super(s);
    code = c;
  }

  static void check(boolean b, int c, String msg) {
    if (!b) throw new Problem(c, msg);
  }
}

@RestControllerAdvice
class Advice {
  @ExceptionHandler(Exception.class)
  ResponseEntity<Result> handle(Exception e) {
    int c = 400;
    String m = "参数错误，请检查必填项和长度";
    if (e instanceof Problem p) {
      c = p.code;
      m = p.getMessage();
    } else if (e instanceof DataIntegrityViolationException) {
      c = 409;
      m = "名称重复或记录有关联数据";
    } else if (e instanceof org.springframework.dao.DataAccessException) {
      c = 503;
      m = "数据服务暂不可用";
    } else if (e instanceof org.springframework.web.servlet.resource.NoResourceFoundException) {
      c = 404;
      m = "接口不存在";
    } else if (!(e instanceof org.springframework.web.bind.MethodArgumentNotValidException
        || e instanceof org.springframework.http.converter.HttpMessageNotReadableException
        || e
            instanceof org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
        || e instanceof org.springframework.web.bind.ServletRequestBindingException)) {
      c = 500;
      m = "服务异常，请稍后重试";
      e.printStackTrace();
    }
    return ResponseEntity.status(c).body(new Result(c, m, null));
  }
}
