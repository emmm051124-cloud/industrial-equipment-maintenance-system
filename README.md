# 铸维｜基于 Spring Boot 与 Vue 3 的工业设备故障报修与维修工单管理系统

## 1 项目简介
设备异常需要交给谁？返修后哪位主管验收？铸维用一张工单串联报修、派单、维修、验收和评价。操作员可追踪自己的记录，主管能从超时清单定位积压环节。仓库内数据均为教学模拟数据。

## 2 信息表

|姓名|学号|负责模块|主要文件或目录|
|---|---|---|---|
|蔡宇奇|24219111303|账号认证、角色权限、设备台账、维修工单、运维大屏与测试（AI 辅助情况见第 12 节）|backend、frontend、docs、schema.sql、data.sql|

## 3 技术栈
JDK 17+（目标字节码 17，本机验证 Corretto 23.0.2）、Spring Boot 3.3.5、Spring JDBC、Bean Validation、Spring Security Crypto 6.3.4、MySQL 8.0.46、Redis 3.0.504（隔离本机实验，建议用受支持版本）、Vue 3.5.13、ExcelJS 4.4.0。前端使用原生 JS 和 Vue 的浏览器构建，无需 npm。Redis 在本项目中必需。

## 4 系统架构
```mermaid
flowchart LR
 U[Edge] --> V[Vue 静态站 18101]
 V -->|HTTP JSON| A[Spring Boot 18100]
 A --> S[业务服务]
 S --> D[Repository / Store / JdbcTemplate]
 D --> M[(MySQL)]
 S --> R[(Redis 会话)]
```

后端位于 backend/src/main/java/cn/forge。Api 负责 HTTP 映射及校验入口。Forge 定义启动配置、输入 DTO、输出 VO 和全局异常处理。Access 管理会话和鉴权，Catalog 管理账号、角色与设备，Orders 实现工单状态机。AccountRepository、CatalogRepository、OrderRepository 分别封装数据查询和写入，Store 处理参数绑定、分页和主键回读；列表仅投影允许公开的列。前端入口 index.html，交互见 app.js，视觉样式见 style.css。

```mermaid
sequenceDiagram
 participant U as 浏览器
 participant A as Access
 participant R as Redis
 participant M as MySQL
 U->>A: 登录
 A->>M: 查询启用账号并比对 BCrypt
 A->>R: 保存随机会话标识和用户编号，2 小时
 A-->>U: 返回 token
 U->>A: Bearer token
 A->>R: 取用户编号，缺失则 401
 A->>M: 校验启用状态、角色和权限
 A-->>U: 无权限 403，合法请求继续校验数据归属与状态
 U->>A: 退出
 A->>R: 删除当前会话
```

## 5 RBAC
Access.need 对每次请求查库校验权限，Catalog.guard 管理目录接口，Orders.scope 限制列表与统计，Orders.own 和 step 校验报修人、工程师及当前状态。权限取多角色并集。管理端修改权限后下一次请求生效。注册固定关联角色 2，初始权限最小。内置角色保留，新增角色可删除。下表为初始权限。

|权限|系统管理员|设备操作员|维修工程师|设备主管|
|---|---|---|---|---|
|user:manage|✓|—|—|—|
|role:manage|✓|—|—|—|
|asset:read|✓|✓|✓|✓|
|asset:create|✓|—|—|✓|
|asset:update|✓|—|—|✓|
|asset:delete|✓|—|—|✓|
|order:read|✓|✓|✓|✓|
|order:create|✓|✓|—|—|
|order:update|✓|✓|—|—|
|order:delete|✓|✓|—|—|
|order:all|✓|—|—|✓|
|order:assign|✓|—|—|✓|
|order:accept|✓|—|✓|—|
|order:finish|✓|—|✓|—|
|order:inspect|✓|—|—|✓|
|order:rate|✓|✓|—|—|
|order:export|✓|—|—|✓|
|log:read|✓|—|—|✓|

## 6 数据库
```mermaid
erDiagram
 sys_user ||--o{ sys_user_role : has
 sys_role ||--o{ sys_user_role : grants
 sys_role ||--o{ sys_role_permission : binds
 sys_permission ||--o{ sys_role_permission : maps
 equipment_category ||--o{ equipment : groups
 equipment ||--o{ fault_report : receives
 sys_user ||--o{ fault_report : reports
 fault_report ||--|| work_order : creates
 sys_user o|--o{ work_order : handles
 work_order ||--o{ repair_record : repairs
 work_order ||--o{ inspection_record : reviews
 work_order ||--o| repair_evaluation : rates
 work_order ||--o{ operation_log : traces
 sys_user ||--o{ operation_log : acts
 sys_user ||--o{ repair_record : writes
 sys_user ||--o{ inspection_record : inspects
 sys_user ||--o{ repair_evaluation : rates
```

|表|用途|
|---|---|
|sys_user|账号、BCrypt 哈希及启用标记|
|sys_role|角色名称|
|sys_permission|操作编码|
|sys_user_role|用户多角色绑定|
|sys_role_permission|角色授权集合|
|equipment_category|设备分类字典|
|equipment|设备名称与位置|
|fault_report|故障描述、报修人、照片|
|work_order|报修单对应的派工、状态和截止时间|
|repair_record|历次维修说明|
|inspection_record|验收或退回意见|
|repair_evaluation|报修人评价|
|operation_log|工单操作时间线|

## 7 功能与边界
- 操作员提交故障描述和可选照片，编辑或删除本人待派单记录，验收后评价。普通账号只看自己的报修。
- 主管管理设备、查看设备历史、派单、验收或退回。工程师只能接收和处理指派给自己的工单。
- 管理员管理用户、角色和授权，查询操作日志。具备管理权限也不跳过报修人和承办人检查。
- 大屏每 30 秒刷新，支持全屏、日/月趋势、分类分布、状态筛选、完成率与超时清单。新工单时限 24 小时。超时按数据库时间、截止时间及未完成状态计算。提醒只在页面内展示。设备有未结单不等于实际停机。导出包含当前账号可见的全部工单，不跟随筛选。
- 已验证项目见 docs/test.txt。种子工单为导入历史，不含完整的逐步操作日志。演示库的 30 条初始记录与多轮测试后的截图数量可能不同。会话只对当前登录注销，停用期间禁止访问，恢复启用后未过期会话可继续使用。待派单删除时移除关联日志。仅面向本机课堂演示，未集成真实传感器、短信及生产部署。
- 已知限制：单张照片为不超过 1 MB 的 PNG 或 JPEG；自定义角色需按业务配套分配读取权限。授权管理员只应授予可信人员。

## 8 接口
完整列表、字段和状态码见 [接口文档](docs/API.md)。答辩流程见 [演示手册](docs/演示.md)。

## 9 本地运行

下载并解压全部文件。下文的项目根目录指同时包含 backend、frontend 和 init.sql 的文件夹。准备 JDK 17 或 21、MySQL 8、Redis 和 Python 3。IDEA 可使用内置 Maven，命令行方式需配置 Maven 和 PowerShell 7。首次下载依赖需联网。

### 1. 初始化 MySQL（首次运行）

选择独立的教学实例，账号需有建库建表权限。若已有同名 forge 库，请先确认用途，不要重复执行初始化脚本。以下方式任选一种。

- HeidiSQL 连接本机 MySQL，分别在两个查询页加载根目录的 schema.sql 和 data.sql，先后按 F9 执行。刷新左侧数据库列表，展开 forge 应有 13 张表。
- 命令行在项目根目录运行以下命令，输入本机数据库密码。

```powershell
mysql -u root -p --default-character-set=utf8mb4
```

进入 mysql 提示符后执行下列命令。init.sql 会依次加载上述两个脚本。

```sql
source init.sql
SHOW TABLES FROM forge;
```

### 2. 启动 Redis

启动本机 Redis 服务。Windows 已有课堂版的用户可在 Redis 目录中运行以下命令并保持窗口开启。已有服务时不用重复启动。

```powershell
.\redis-server.exe --bind 127.0.0.1 --port 6379
```

另开终端执行 redis-cli ping，默认无密码时应返回 PONG。若配置了认证，请在后端设置 REDIS_PASSWORD。

### 3. 启动后端（两种方式任选其一）

**方式一：IntelliJ IDEA**

1. 选择“文件 → 打开”，选中 backend/pom.xml，作为 Maven 项目打开。
2. 按 Ctrl+Alt+Shift+S 打开“项目结构”。在“项目”中选 JDK 17 或 21，语言级别选 17。在“模块 → forge → 源”确认语言级别为 17 或继承项目的 17。pom.xml 已指定 Java 17。
3. 右键 pom.xml，选择“Maven → 同步项目”。等待依赖下载及索引完成。外部库应包含 Spring 依赖。
4. 打开 src/main/java/cn/forge/Forge.java。在“运行 → 编辑配置”中新建“应用程序”配置，主类填 cn.forge.Forge，选择 forge 模块。若已有 Forge 配置，直接编辑。通过“修改选项 → 环境变量”逐项填写以下变量。
   - DB_USER 填本机 MySQL 用户名，例如 root。
   - DB_PASSWORD 填本机 MySQL 密码，不要使用网页演示密码。
   - DB_PORT 填 MySQL 实际端口，通常为 3306。
   - REDIS_PORT 填 Redis 实际端口，通常为 6379。
5. 应用并运行该配置，控制台出现 Started Forge 后保持运行。不要将本机数据库密码写入源码或提交仓库。

**方式二：PowerShell 7**

在项目根目录按实际连接信息调整并执行以下命令。

```powershell
$env:DB_USER='root'
$env:DB_PASSWORD=Read-Host '本机 MySQL 密码' -MaskInput
$env:DB_PORT='3306'
$env:REDIS_PORT='6379'
mvn -f backend/pom.xml spring-boot:run
```

### 4. 启动前端并登录

在项目根目录另开终端，执行以下命令并保持窗口开启。

```powershell
python -m http.server 18101 --bind 127.0.0.1 --directory frontend
```

浏览器打开 http://127.0.0.1:18101 ，使用第 10 节的账号登录。依次使用 operator 报修、chief 派单、tech 接单并提交维修结果、chief 验收、原报修人 operator 评价。admin 用于用户和角色管理。

### 5. 常见问题

- Java 代码标红：先检查项目 SDK 和模块语言级别。若依赖下载中断，恢复网络后在 Maven 工具窗口重新加载所有项目。在根目录执行 mvn -f backend/pom.xml compile 可单独检查编译结果。
- 数据库连接失败：核对端口、账号、密码、forge 库和表是否齐全。修改环境变量后重启后端。
- Redis 连接失败：核对服务、端口及认证设置。不要重复启动占用同一端口的服务。
- 提示端口被占用：确认 18100 后端或 18101 前端是否已经运行。只保留一套服务。
- 无法打开网页：确认前端终端仍在运行，检查 18101 地址。若页面能打开但请求失败，检查 18100 后端控制台。

可选回归测试仅对教学库执行。安装 Python requests 后在根目录执行 python verify.py，每轮会保留一张已完成工单。终端启动的服务可用 Ctrl+C 停止。

## 10 演示账号
仅限隔离的演示环境。五个种子账号密码均为 Forge2026。

|账号|身份|
|---|---|
|admin|系统管理员|
|operator|设备操作员|
|lin|另一名设备操作员，用于归属测试|
|tech|维修工程师|
|chief|设备主管|

## 11 第三方声明
前端分发 Vue 和 ExcelJS 浏览器版本，许可证见 frontend/Vue-LICENSE 及 ExcelJS-LICENSE。Spring Boot、MySQL Connector/J、Lettuce 等依赖由 Maven 解析，见 pom.xml。验证脚本使用 Python requests。未套用现成全栈后台。参考用户提供的任务书、课程模板及前期课程实验中的登录需求。

[验收步骤与测试记录](docs/验收.md)

## 12 AI 使用
见 [AI 使用与核心提示词原文](docs/prompts.md)。演示前请依据真实个人修改记录补充说明。
