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
在项目根目录操作。启动 MySQL 8 和 Redis，使用独立空库 forge，禁止在已有同名业务库重复初始化。MySQL 账号需有建库建表权限。首次 Maven 构建需联网。

1. 在根目录执行 mysql -u root -p --default-character-set=utf8mb4，输入本机密码。在 mysql 命令行执行 source init.sql 即可一次加载两个脚本，也可依次执行以下两行。也可以在 HeidiSQL 两个空白查询页依次加载两个文件并分别按 F9。
```sql
source schema.sql
source data.sql
```
2. 用 redis-cli ping 确认返回 PONG。Windows 课堂版可在 Redis 目录执行 redis-server.exe --bind 127.0.0.1 --port 6379，保持窗口打开。
3. 在 PowerShell 运行后端。若配置了 Redis 密码，另设 REDIS_PASSWORD。IDEA 用户可直接导入 backend/pom.xml，选择 JDK 17 或 21，将下列变量填入 Forge 运行配置并启动 Forge.main。
```powershell
$env:DB_USER='root'
$env:DB_PASSWORD=Read-Host '本机 MySQL 密码' -MaskInput
$env:DB_PORT='3306'
$env:REDIS_PORT='6379'
mvn -f backend/pom.xml spring-boot:run
```
上例使用 PowerShell 7。后端地址 http://127.0.0.1:18100/api 。请勿将真实密码提交仓库。

4. 另开终端，在项目根目录执行以下命令，浏览器访问 http://127.0.0.1:18101 。需要 Python 3，亦可用其他静态服务器在相同端口托管 frontend。
```
python -m http.server 18101 --bind 127.0.0.1 --directory frontend
```
5. 可选回归测试仅对演示库运行。安装 requests 后执行 python verify.py。每轮会保留一张已完成工单。使用 Ctrl+C 停止前后端。若端口已占用，优先检查是否已有实例。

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
