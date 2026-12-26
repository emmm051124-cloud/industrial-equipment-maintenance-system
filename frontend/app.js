const menus = {
  board: ["运维大屏", "order:read", "◫"],
  orders: ["维修工单", "order:read", "▤"],
  assets: ["设备台账", "asset:read", "▥"],
  users: ["用户管理", "user:manage", "◎"],
  roles: ["角色权限", "role:manage", "◇"],
  logs: ["操作日志", "log:read", "◷"],
};
const states = ["待派单", "待接单", "维修中", "待验收", "待评价", "已完成"];
const orderCols = {
  id: "编号",
  asset: "设备",
  detail: "故障描述",
  reporter: "报修人",
  technician: "工程师",
  status: "状态",
  due_at: "截止时间",
};
const fields = {
  assets: { id: "编号", name: "设备名称", kind: "分类", location: "位置" },
  users: { id: "编号", name: "账号", enabled: "状态", roles: "角色" },
  roles: { id: "编号", name: "角色", ids: "权限数量" },
  logs: {
    order_id: "工单编号",
    asset: "设备名称",
    name: "操作人",
    roles: "当前角色",
    note: "操作内容",
    created_at: "时间",
  },
};
const actions = [
  ["assign", "派单"],
  ["accept", "接单"],
  ["finish", "提交维修结果"],
  ["inspect", "通过"],
  ["rate", "评价"],
];
const app = Vue.createApp({
  data: () => ({
    monthly: false,
    full: false,
    labels: {
      "asset:create":"新增设备","asset:delete":"删除设备","asset:read":"查看设备","asset:update":"编辑设备",
      "log:read":"查看操作日志","order:accept":"接收工单","order:all":"查看全部工单","order:assign":"分派工单",
      "order:create":"提交报修","order:delete":"删除工单","order:export":"导出工单","order:finish":"提交维修结果",
      "order:inspect":"验收与退回","order:rate":"维修评价","order:read":"查看工单","order:update":"编辑工单",
      "role:manage":"管理角色权限","user:manage":"管理用户"
    },
    menus,
    states,
    name: "",
    password: "",
    reg: false,
    notice: "",
    me: null,
    view: "",
    board: null,
    rows: [],
    page: 1,
    total: 0,
    q: "",
    status: "",
    late: false,
    asset: "",
    modal: "",
    f: {},
    options: [],
    action: "",
    now: "",
    busy: false,
  }),
  computed: {
    isOrder() {
      return ["orders", "board"].includes(this.view);
    },
    cols() {
      return fields[this.view] || orderCols;
    },
    addable() {
      return this.view === "orders"
        ? this.can("order:create")
        : this.view === "assets"
          ? this.can("asset:create")
          : ["users", "roles"].includes(this.view);
    },
    stats() {
      let b = this.board,
        n = b.states.reduce((x, y) => x + y.n, 0);
      return [
        ["设备总数", b.assets, "有未结工单设备 " + b.active + " 台"],
        ["工单总数", n, "当前账号可见"],
        [
          "维修完成率",
          n ? Math.round((this.count("已完成") * 100) / n) + "%" : "—",
          "已完成 " + this.count("已完成") + " 单",
        ],
        ["超时提醒", b.late, "查看超时工单 →"],
      ];
    },
    days() {
      let a = Array.from({ length: 7 }, (_, i) => {
        let d = new Date();
        if (this.monthly) {
          d.setDate(1);
          d.setMonth(d.getMonth() + i - 6);
          return {
            label: d.getMonth() + 1 + "月",
            n: this.board.months.find((v) => v.dayno == 6 - i)?.n || 0,
          };
        }
        d.setDate(d.getDate() + i - 6);
        return {
          label: d.getMonth() + 1 + "/" + d.getDate(),
          n: this.board.days.find((v) => v.dayno == 6 - i)?.n || 0,
        };
      });
      let max = Math.max(1, ...a.map((d) => d.n));
      return a.map((d) => ({ ...d, y: 130 - (100 * d.n) / max }));
    },
    points() {
      return this.days.map((d, i) => 25 + i * 85 + "," + d.y).join(" ");
    },
  },
  methods: {
    say(m) {
      this.notice = m;
      clearTimeout(this.timeout);
      this.timeout = setTimeout(() => (this.notice = ""), 3500);
    },
    async api(path, method = "GET", data) {
      const r = await fetch("http://127.0.0.1:18100/api/" + path, {
        method,
        headers: {
          "Content-Type": "application/json",
          Authorization: "Bearer " + (sessionStorage.token || ""),
        },
        body: JSON.stringify(data),
      });
      if (r.status === 401) {
        sessionStorage.removeItem("token");
        this.me = null;
        this.modal = "";
      }
      const v = await r.json();
      if (!r.ok) throw Error(v.message);
      return v.data;
    },
    async enter() {
      let r = await this.api(this.reg ? "register" : "login", "POST", {
        name: this.name,
        password: this.password,
      });
      this.password = "";
      if (this.reg) {
        this.reg = false;
        return this.say("注册成功，请登录");
      }
      sessionStorage.token = r.token;
      await this.init();
    },
    async init() {
      this.me = await this.api("me");
      this.board = null;
      this.rows = [];
      this.go(Object.keys(menus).find((k) => this.can(menus[k][1])) || "");
    },
    async exit() {
      await this.api("logout", "POST");
      sessionStorage.removeItem("token");
      this.me = null;
      this.view = "";
      this.name = "";
    },
    can(p) {
      return this.me?.permissions.includes(p);
    },
    count(s) {
      return this.board.states.find((d) => d.name === s)?.n || 0;
    },
    fmt(x) {
      return String(x).slice(0, 16).replace("T", " ");
    },
    orderNo(id) { return "GD" + String(id).padStart(4, "0"); },
    show(r, k) {
      if (k === "order_id" || (k === "id" && this.isOrder)) return this.orderNo(r[k]);
      if (k === "status") return (r.late ? "超时 · " : "") + r[k];
      if (k === "enabled") return r[k] ? "启用" : "禁用";
      if (k === "ids" && this.view === "roles")
        return r.ids ? r.ids.split(",").length : 0;
      return k.endsWith("_at") ? this.fmt(r[k]) : r[k] || "—";
    },
    go(k, late = false, status = "", asset = "") {
      Object.assign(this, {
        view: k,
        late,
        status,
        asset,
        q: "",
        rows: [],
        page: 1,
      });
      return this.load();
    },
    search() {
      this.page = 1;
      return this.load();
    },
    history(r) {
      this.go("orders", false, "", r.id);
    },
    async load() {
      let k = this.view;
      if (!k) return;
      let n = (this.seq = (this.seq || 0) + 1);
      const me = await this.api("me");
      if (n !== this.seq) return;
      this.me = me;
      if (!this.can(menus[k][1])) return this.init();
      if (k === "board") {
        const b = await this.api("board");
        if (n !== this.seq) return;
        this.board = b;
      }
      let data = await this.api(
        (this.isOrder ? "orders" : k) +
          "?" +
          new URLSearchParams({
            q: this.q,
            page: this.page,
            size: k === "board" ? 4 : 8,
            status: this.status,
            late: this.late,
            ...(this.asset ? { asset: this.asset } : {}),
          }),
      );
      if (n !== this.seq) return;
      this.rows = data.rows;
      this.total = data.total;
      if (!this.rows.length && this.page > 1) {
        this.page--;
        return this.load();
      }
    },
    actions(r) {
      let a = actions[states.indexOf(r.status)];
      if (!a || !this.can("order:" + a[0])) return [];
      if (
        (["accept", "finish"].includes(a[0]) && r.engineer !== this.me.id) ||
        (a[0] === "rate" && r.owner !== this.me.id)
      )
        return [];
      return a[0] === "inspect" ? [a, ["reject", "返修"]] : [a];
    },
    editable(r, op) {
      return this.isOrder
        ? r.owner === this.me.id &&
            r.status === "待派单" &&
            this.can("order:" + op)
        : this.view !== "assets" || this.can("asset:" + op);
    },
    async detail(r) {
      this.f = await this.api("orders/" + r.id);
      this.modal = "工单详情";
    },
    async step(r, a) {
      this.action = a[0];
      this.f = { id: r.id, asset: r.asset, detail: r.detail };
      if (this.action === "assign")
        this.options = await this.api("options/engineers");
      this.modal = a[1] + " · " + this.orderNo(r.id);
    },
    async edit(r) {
      this.action = "";
      if (this.isOrder) {
        this.f = r ? await this.api("orders/" + r.id) : {};
        this.options = [];
        let p = 1,
          res;
        do {
          res = await this.api("assets?size=100&page=" + p++);
          this.options.push(...res.rows);
        } while (this.options.length < res.total && res.rows.length);
      } else {
        this.f = {
          enabled: 1,
          ...r,
          ids: r?.ids ? r.ids.split(",").map(Number) : [],
        };
        this.options = await this.api(
          "options/" +
            { users: "roles", roles: "permissions", assets: "categories" }[
              this.view
            ],
        );
      }
      this.modal =
        (r ? "编辑" : "新增") + (this.isOrder ? "报修" : menus[this.view][0]);
    },
    photo(e) {
      let file = e.target.files[0];
      if (!file) return;
      if (file.size > 1000000) {
        e.target.value = "";
        return this.say("图片过大");
      }
      let reader = new FileReader();
      reader.onload = () => (this.f.photo = reader.result);
      reader.readAsDataURL(file);
    },
    async save() {
      if (this.busy) return;
      let payload = this.f;
      if (this.action === "finish") {
        const { cause, work, result } = this.f;
        if (!cause || !work || !result) return this.say("请填写完整的维修记录");
        payload = { note: "维修记录\n故障原因：" + cause + "\n维修措施：" + work + "\n维修结果：" + result };
      }
      this.busy = true;
      try {
        const id = this.f.id,
          k = this.isOrder ? "orders" : this.view;
        await this.api(
          k + (id ? "/" + id : "") + (this.action ? "/" + this.action : ""),
          id && !this.action ? "PUT" : "POST",
          payload,
        );
        this.modal = "";
        this.say(this.action === "finish" ? "已提交，等待主管验收" : "操作成功");
        await this.load();
      } finally {
        this.busy = false;
      }
    },
    async del(r) {
      if (confirm("确认删除 " + (this.isOrder ? this.orderNo(r.id) : r.name) + "？")) {
        await this.api(
          (this.isOrder ? "orders" : this.view) + "/" + r.id,
          "DELETE",
        );
        await this.load();
      }
    },
    async exportFile() {
      let rows = [Object.values(orderCols)],
        p = 1,
        r;
      do {
        r = await this.api("export?page=" + p++);
        r.rows.forEach((x) =>
          rows.push(Object.keys(orderCols).map((k) => this.show(x, k))),
        );
      } while (rows.length <= r.total && r.rows.length);
      const book = new ExcelJS.Workbook(),
        sheet = book.addWorksheet("工单");
      sheet.addRows(rows);
      sheet.columns.forEach(
        (c, i) => (c.width = [10, 24, 46, 16, 16, 24, 25][i]),
      );
      sheet.getRow(1).font = { bold: true, color: { argb: "FFFFFFFF" } };
      sheet.getRow(1).fill = {
        type: "pattern",
        pattern: "solid",
        fgColor: { argb: "FF12524F" },
      };
      sheet.views = [{ state: "frozen", ySplit: 1 }];
      sheet.autoFilter = "A1:G1";
      let a = document.createElement("a");
      a.href = URL.createObjectURL(new Blob([await book.xlsx.writeBuffer()]));
      a.download = "全部可见工单.xlsx";
      a.click();
      setTimeout(() => URL.revokeObjectURL(a.href), 1500);
    },
    async screen() {
      if (this.full) {
        this.full = false;
        if (document.fullscreenElement) await document.exitFullscreen();
        return;
      }
      this.full = true;
      try {
        await document.documentElement.requestFullscreen();
      } catch {
        this.say("当前浏览器限制原生全屏，已展开内容区，按 Esc 退出");
      }
    },
  },
  watch: {
    me(value) {
      if (!value && this.full) this.screen();
    },
  },
  mounted() {
    document.addEventListener("fullscreenchange", () => {
      this.full = !!document.fullscreenElement;
    });
    document.addEventListener("keydown", e => {
      if (e.key === "Escape" && this.full) this.screen();
    });

    if (sessionStorage.token) this.init().catch((e) => this.say(e.message));
    setInterval(
      () => (this.now = new Date().toLocaleTimeString("zh-CN")),
      1000,
    );
    setInterval(() => {
      if (this.me && this.view === "board" && !this.modal)
        this.load().catch((e) => this.say(e.message));
    }, 30000);
  },
});
app.config.errorHandler = (e, vm) =>
  vm.say(e.message === "Failed to fetch" ? "请检查后端服务" : e.message);
app.mount("#app");
