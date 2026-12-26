# AI 使用记录

工具为 OpenAI Codex。课程任务书及课堂讨论确定了分层、认证、数据表、业务状态和现场验收条件。以下为用户驱动核心实现的原始文字（保留原有表述，省略对话中的 Markdown 强调符号）。授权和个人资料不放入公开记录。

|原文|对应模块与文件|实际修改记录|
|---|---|---|
|有没有 得分可以更高一点的内容|README.md、docs/权限.md|AI 对照评分要求提出工业设备报修选题，用户确认选题。|
|符合这里面的全部要求吗|backend/src/main/java/cn/forge/ 下的 Access.java、Catalog.java、Api.java、Forge.java、Store.java、schema.sql、data.sql|AI 对照任务书编排认证、权限、参数校验与数据库设计。|
|按这个方案做增加可视化大屏、超时提醒等特色功能|Orders.java、frontend/index.html、frontend/app.js、frontend/style.css、verify.py|AI 生成并调试业务和前端代码，补充按月趋势、超时过滤与 Excel 导出，用浏览器和 HTTP 脚本验证。|
|请完成项目开发、功能测试、Git 初始化、代码提交及远程仓库推送，并完善 README.md、.gitignore、数据库初始化脚本和项目部署运行说明。|README.md、.gitignore、init.sql、docs/|AI 整理公开版文档，剔除个人资料和本机配置。|

任务上下文包含用户给出的课程任务书及前文确认的四角色、十三表方案。AI 完成了源代码、演示数据、验证脚本与文档初稿。最终实现选用 Redis 服务端会话替代初步设想的 JWT 黑名单。当前没有可核实的学生手工代码修改记录，不将 AI 调试记为学生手写。后续个人修改可通过追加 Git 提交和修订本文件记录。

## 后续调整

- “工程师 #3  这种是什么意思  这些都要修改  还有操作日志这里 有没有更清晰的表述方式”对应 Orders.java 和 frontend 下的页面与脚本。AI 调整派单说明、工单编号和日志详情，并核对已有工单记录。
- “满足这些了吗 这些要全部满足”对应三个 Repository、服务层、verify.py 和验收文档。AI 将查询和写入从业务层移到数据访问层，使用独立库验证。作者授权仅在 README 信息表中公开姓名和学号。
