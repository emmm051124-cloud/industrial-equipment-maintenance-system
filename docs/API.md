# HTTP 接口速查
请求前缀 /api。除注册、登录外均带 Authorization: Bearer 会话标识。请求和响应使用 JSON。返回结构为 code、message、data。HTTP 400 表示校验失败，401 表示未通过认证，403 表示越权，404 表示记录不存在，409 表示冲突或状态不符。列表 data 为 rows 和 total；page 从 1 开始，size 默认为 8、最大 100，q 为关键词。id 为路径数字。

|方法和路径|输入或用途|权限|
|---|---|---|
|POST /register、POST /login|name、password。登录返回 data.token|公开|
|GET /me、POST /logout|当前用户、角色和权限；注销会话|已登录|
|GET /board|可见范围聚合|order:read|
|GET /users、/roles、/assets|page、size、q、可选 id|user:manage、role:manage、asset:read|
|POST /users、PUT /users/{id}、DELETE /users/{id}|name、password、enabled 取 0/1、ids 为角色编号数组。编辑时密码可空|user:manage|
|POST /roles、PUT /roles/{id}、DELETE /roles/{id}|name、ids 为权限编号数组|role:manage|
|POST /assets、PUT /assets/{id}、DELETE /assets/{id}|name、location、category 分类编号|asset:create、update、delete|
|GET /options/roles、/options/permissions、/options/categories、/options/engineers|查询可选项|依次为 user:manage、role:manage、asset:read、order:assign|
|GET /orders、GET /orders/{id}|分页及 q、status、asset、late；详情含时间线和照片|order:read，order:all 扩大可见范围|
|POST /orders、PUT /orders/{id}、DELETE /orders/{id}|equipment 设备编号、detail 描述、photo 可选图片 Data URL；删除无正文|order:create、update、delete|
|POST /orders/{id}/assign|engineer 用户编号|order:assign|
|POST /orders/{id}/accept|空对象 {}|order:accept|
|POST /orders/{id}/finish|note 维修内容|order:finish|
|POST /orders/{id}/inspect、POST /orders/{id}/reject|note 验收或返修意见|order:inspect|
|POST /orders/{id}/rate|note 评价|order:rate|
|GET /logs|page、size、q|log:read|
|GET /export|page，每页 100 条，前端生成 xlsx|order:export 和 order:read|

示例：POST /login 的正文为 {"name":"operator","password":"Forge2026"}。登录后 POST /orders 的正文为 {"equipment":1,"detail":"主轴异响"}。请求与断言可参考根目录 verify.py。
日志查询 q 支持工单编号（例如 GD0036 或 36）、设备名称、操作人账号、当前角色及操作内容。角色列显示查询时的角色。派单目标须已启用，绑定维修工程师角色且具有接单权限。
