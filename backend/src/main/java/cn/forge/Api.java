package cn.forge;

import static cn.forge.Result.ok;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class Api {
  final Access auth;
  final Catalog catalog;
  final Orders orders;

  Api(Access a, Catalog c, Orders o) {
    auth = a;
    catalog = c;
    orders = o;
  }

  @PostMapping("/register")
  Result register(@Valid @RequestBody Form f) {
    return ok(auth.register(f));
  }

  @PostMapping("/login")
  Result login(@Valid @RequestBody Form f) {
    return ok(auth.login(f));
  }

  @PostMapping("/logout")
  Result logout() {
    auth.logout();
    return ok(null);
  }

  @GetMapping("/me")
  Result me() {
    return ok(auth.me());
  }

  @GetMapping("/board")
  Result board() {
    return ok(orders.board());
  }

  @GetMapping("/options/{k}")
  Result options(@PathVariable String k) {
    return ok(catalog.options(k));
  }

  @GetMapping("/{k:assets|users|roles}")
  Result list(
      @PathVariable String k,
      @RequestParam(defaultValue = "1") int page,
      @RequestParam(defaultValue = "8") int size,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(required = false) Integer id) {
    return ok(catalog.list(k, page, size, q, id));
  }

  @PostMapping("/{k:assets|users|roles}")
  Result add(@PathVariable String k, @Valid @RequestBody Form f) {
    return ok(catalog.save(k, null, f));
  }

  @PutMapping("/{k:assets|users|roles}/{id}")
  Result update(@PathVariable String k, @PathVariable int id, @Valid @RequestBody Form f) {
    return ok(catalog.save(k, id, f));
  }

  @DeleteMapping("/{k:assets|users|roles}/{id}")
  Result del(@PathVariable String k, @PathVariable int id) {
    catalog.remove(k, id);
    return ok(null);
  }

  @GetMapping("/orders")
  Result page(
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "") String status,
      @RequestParam(defaultValue = "1") int page,
      @RequestParam(defaultValue = "8") int size,
      @RequestParam(required = false) Integer asset,
      @RequestParam(defaultValue = "false") boolean late) {
    return ok(orders.page(q, status, page, size, asset, late));
  }

  @GetMapping("/orders/{id}")
  Result get(@PathVariable int id) {
    return ok(orders.detail(id));
  }

  @PostMapping("/orders")
  Result report(@Valid @RequestBody Report r) {
    return ok(orders.save(null, r));
  }

  @PutMapping("/orders/{id}")
  Result edit(@PathVariable int id, @Valid @RequestBody Report r) {
    return ok(orders.save(id, r));
  }

  @DeleteMapping("/orders/{id}")
  Result delete(@PathVariable int id) {
    orders.delete(id);
    return ok(null);
  }

  @PostMapping("/orders/{id}/{action}")
  Result step(@PathVariable int id, @PathVariable String action, @Valid @RequestBody Step s) {
    orders.step(id, action, s);
    return ok(null);
  }

  @GetMapping("/logs")
  Result logs(
      @RequestParam(defaultValue = "1") int page,
      @RequestParam(defaultValue = "8") int size,
      @RequestParam(defaultValue = "") String q) {
    return ok(orders.logs(page, size, q));
  }

  @GetMapping("/export")
  Result export(@RequestParam(defaultValue = "1") int page) {
    auth.need("order:export");
    return ok(orders.page("", "", page, 100, null, false));
  }
}
