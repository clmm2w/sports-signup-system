# AI 报名助手

系统内置的 AI 报名助手采用“固定知识优先、Kimi 补充、业务状态以数据库为准”的方式回答操作问题。

## 上线准备

### 1. 数据库初始化

后端通过 Flyway 在启动时自动执行尚未应用的版本化脚本
`src/main/resources/db/migration/V20260724_01__ai_assistant_practical.sql`。现有数据库首次启动时会建立迁移基线并创建 AI 表；同一版本不会重复执行。

初始化只新增：

- `ai_knowledge`：管理员可维护的系统帮助知识。
- `ai_chat_log`：脱敏后的提问、回答、Token 用量和用户反馈。

如果生产环境的应用数据库账号没有 DDL 权限，请先用具备权限的账号手动执行脚本，再配置：

```bash
cd sign-up-backend
mysql -u <迁移用户名> -p <数据库名> < src/main/resources/db/migration/V20260724_01__ai_assistant_practical.sql
```

```properties
AI_DATABASE_MIGRATION_ENABLED=false
```

### 2. 配置后端环境变量

不要把真实密钥写入源码、前端环境变量或 Git。

```properties
KIMI_API_KEY=在部署平台中配置
KIMI_BASE_URL=https://api.moonshot.cn/v1
KIMI_MODEL=kimi-k2.5
```

其他可选配置：

```properties
KIMI_MAX_COMPLETION_TOKENS=500
KIMI_REQUEST_TIMEOUT_SECONDS=75
AI_STREAM_TIMEOUT_MS=90000
AI_WORKER_THREADS=4
AI_RATE_LIMIT_PER_MINUTE=12
AI_RATE_LIMIT_PER_DAY=100
AI_DIRECT_ANSWER_ENABLED=true
```

国内开放平台密钥使用 `api.moonshot.cn`。如果密钥来自其他 Kimi 开放平台环境，请根据对应控制台修改 `KIMI_BASE_URL`。请求格式为 OpenAI 兼容的 Chat Completions API，并通过 SSE 接收流式内容。

## 用户端能力

- 登录后所有业务页面右下角显示“报名助手”。
- 根据当前页面展示快捷问题。
- 在赛事详情页自动携带当前 `eventId`。
- 后端结合当前角色、单位绑定、赛事审核、报名时间、确认参赛和报名状态生成答案。
- 回答可附带“前往运动员管理”“修改当前报名”等站内跳转按钮。
- 支持停止生成和“有帮助/没有帮助”反馈。
- 精确命中知识库的问题不调用模型，不消耗模型 Token。

## 管理端能力

系统管理员进入“系统配置”后可以：

- 查看 Kimi API 配置状态。
- 查看累计提问、今日提问、模型回答、待补充问题和 Token 用量。
- 查看高频未解决问题。
- 新增、编辑、启停和删除知识条目。
- 为知识条目配置适用角色和站内跳转。

赛事主办方可以使用助手，但不能维护全局知识库。

## 安全边界

- Kimi API Key 仅从 Spring Boot 后端环境变量读取。
- 模型不直接访问数据库，也不能直接报名、撤回、删除或审核。
- 客户端提交的单位 ID 不参与权限判断，单位范围始终取自登录用户。
- 手机号、身份证号、邮箱、密码和常见 API Key 格式会在发送模型和写入日志前脱敏。
- 问题最长 800 字，只携带最近 6 条历史消息。
- 默认限制每个账号每分钟 12 次、每天 100 次。
- 固定知识和数据库实时状态优先于模型生成内容。

## 主要接口

| 接口 | 用途 |
| --- | --- |
| `POST /api/ai/chat/stream` | 登录用户的 SSE 流式问答 |
| `PUT /api/ai/logs/{id}/feedback` | 提交回答是否解决问题 |
| `GET /api/ai/status` | 查看模型是否已配置 |
| `GET /api/ai/admin/knowledge` | 管理员查看知识库 |
| `POST /api/ai/admin/knowledge` | 管理员新增知识 |
| `PUT /api/ai/admin/knowledge/{id}` | 管理员修改知识 |
| `DELETE /api/ai/admin/knowledge/{id}` | 管理员删除知识 |
| `GET /api/ai/admin/stats` | 管理员查看使用统计 |

## 本地验证

```bash
cd sign-up-backend
sh ./mvnw test

cd ../sign-up-frontend
npm run build
```

Kimi 官方接口说明：

- [API Overview](https://platform.kimi.ai/docs/api/overview)
- [Create Chat Completion](https://platform.kimi.ai/docs/api/chat)
