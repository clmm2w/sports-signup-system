# AI 报名助手

开发和评审请先阅读 [AI 功能开发规范](./ai-development-guidelines.md)。

管理员和编排员可以从报名助手上传规程进入[跆拳道规程建赛助手](./ai-event-builder.md)，在对话中核对配置后创建待审核赛事。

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
KIMI_MODEL=kimi-k2.6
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

默认模型为 `kimi-k2.6`。升级已有环境时，请同步检查 `.env.local` 或服务环境变量中的 `KIMI_MODEL`；显式配置会覆盖代码默认值。若模型返回 404，请先检查该密钥的 `/models` 列表，确认模型存在且有调用权限。

国内开放平台密钥使用 `api.moonshot.cn`。如果密钥来自其他 Kimi 开放平台环境，请根据对应控制台修改 `KIMI_BASE_URL`。请求格式为 OpenAI 兼容的 Chat Completions API，并通过 SSE 接收流式内容。

## 用户端能力

- 登录后所有业务页面右下角显示“报名助手”。
- 根据当前页面展示快捷问题。
- 在赛事详情页自动携带当前 `eventId`。
- 后端结合当前角色、单位绑定、赛事审核、报名时间、确认参赛和报名状态生成答案。
- 回答可附带“前往运动员管理”“修改当前报名”等站内跳转按钮。
- 支持停止生成和“有帮助/没有帮助”反馈。
- 精确命中知识库的问题不调用模型，不消耗模型 Token。

## 微信小程序报名助手

- 可从「我的」或浮窗打开报名助手。游客和运动员可以搜索已公开赛事，查询报名是否开放、截止时间、项目组别和规程入口，或查看运动会已公开的赛程和成绩。正式规程以主办方原文件为准。常规赛事的对阵和成绩由编排系统提供，回答可跳转到对应页面。
- 单位管理员登录后可查询本单位的确认参赛、草稿、提交状态和已提交的参赛运动员名单。名单列出姓名和项目，按运动员统计人数，超过 20 人可打开报名详情查看完整名单。可在对话中查看本单位的驳回要点，核对组别配置、报名状态以及是否能撤回或重报。
- 新版小程序带 `X-Miniapp-Ai-Routing: 1` 请求公开赛事问答。报名系统检查本轮提问，再由 Kimi 在三秒内选择公开查询工具。服务端用原问题里的范围执行查询并返回结果。模型不可用时使用报名系统原有的查询规则。报名记录、查询结果和聊天历史由报名系统按权限处理。旧版小程序继续使用原有路由。
- 小程序的名单、人数和进度由报名系统查询。编辑器收到明确的分步请求时，可让 Kimi 为已有操作说明标记步骤，预算为六秒。两类模型调用共用四路并行预算。日志记录问题类别、答复来源、耗时、模型用量和反馈。
- `POST /api/ai/miniapp/public-chat` 接收提问和可选赛事编号。单位报名信息由登录后的 `POST /api/ai/miniapp/chat` 提供。客户端明确给出的赛事年份和地点会约束查询。遇到同名赛事，选中赛事后可继续原问题。
- 报名截止与规程入口可以一并查询。资格核验读取当前赛事发布的规程版本，引用 PDF 页码、DOCX 段落或表格行。支持明确的周岁基准日、含首尾的出生日期区间和明示不限年龄。规程与报名配置冲突、条款互相冲突、扫描件无法提取文字或遇到未支持的例外时，助手提示需要核对的内容。
- 单位管理员可以提供运动员姓名，或询问报名表中选中的运动员。系统按当前单位读取可用档案、报名专用出生日期、已报项目和适用名额，并复用提交时的年龄、组别、类型及级别校验。遇到同名、项目范围不清、出生时间跨越边界、组合成员不足或多队范围缺失时，助手会追问。运动员账号可核对本人已关联的档案和已报项目，单位名额由单位管理员核对。
- 运动会按本学院名单核对项目、接力成员和名额。运动会学生名单没有可用于资格核验的出生日期关联，年龄仍需单独核对。明确写出的户籍、学籍、持证或选拔等条件会引用原文并提示人工核验。实际提交会重新检查资格和名额。
- 运动会成绩可联动编排端按项目和选手缩小读取范围，再核对组别、轮次和名次。编排端使用旧版接口时会分批读取已发布结果。条目超过读取预算时，助手会提示无法完成核对并提供成绩页入口。
- 登录后的会话在服务器进程内按账号、单位和角色保存已核实的查询范围。空闲 30 分钟、请求落到另一实例或进程重启时，接口提示重新说明范围。用户本轮明确给出的筛选会覆盖历史条件。待审核人数按报名记录整体状态统计。

### 预发布验收

在同一小程序体验包中验证游客、运动员和单位管理员。直接请求公开入口时，使用无登录令牌的 POST，检查 HTTP 200、业务码 200 和响应头 `X-Miniapp-Ai-Version: 2`。无令牌请求私有入口应返回 HTTP 401。单位管理员应只能查询自己单位的记录。记录体验包版本和实际请求地址。

回归至少覆盖以下路径。

| 场景 | 预期 |
| --- | --- |
| 按明确年份或地点查询同名赛事 | 时间、详情和链接来自符合条件的赛事。无匹配时提示重新选择。 |
| 男子 100 米第 1 名，或查询指定选手 | 区分个人项目和接力，说明轮次歧义，只输出匹配范围内已发布的结果。 |
| 先看团体组，再问个人组待审核人数 | 使用个人组，后续追问沿用这次筛选。 |
| 询问年龄资格，以及同时询问截止和规程 | 引用当前规程与实际组别。日期不足时追问，版本变化或证据冲突时暂停判断。截止与规程逐项回答。 |
| 核对已选运动员、同名档案、已报项目和剩余名额 | 只读取有权查看的数据。分别核对已报项目、名额用尽、规程冲突和额外资格条款，以及追问后是否保留同一运动员。 |
| 打开报名记录后返回助手，切换账号、单位或记录 | 同一范围可继续，切换范围清除旧筛选。身份复核进行中及失败后，私有答复不可见。 |
| 单副本重启、切换后端副本、弱网或上游发布状态变化 | 会话失效时明确提示，接口故障和未发布状态可区分。 |

Prometheus 中按入口检查 `ai_miniapp_http_duration_seconds_bucket` 的 P50、P95 和 P99，并用 `ai_miniapp_responses_total` 区分正常回包、上游故障、数据读取失败和限流。按 `ai_miniapp_context_expired_total` 检查会话失效率。`ai_miniapp_model_calls_total` 和 `ai_miniapp_model_tokens_total` 记录实际步骤格式化调用和 Token 用量，模型费用按部署配置对应的账单费率计算。体验包的端到端耗时从提交问题测到答复可见，包含身份复核、网络和渲染。人工核对标注问题的事实和预期澄清，得到准确率及澄清命中率。

`MiniappAiReleaseGateTest` 用合成赛事和签名测试令牌校验 HTTP 契约、事实、澄清、拒答和故障回包。它会输出一行 `MINIAPP_AI_RELEASE_GATE` JSON。耗时表示本地 MockMvc 请求路径。

```bash
cd sign-up-backend
sh ./mvnw -q -Dtest=MiniappAiReleaseGateTest test
```

`scripts/miniapp_assistant_smoke.py` 通过 HTTP 运行已标注的小程序问答案例。将报名 API 的完整基地址（含 `/api`）传入 `--base-url`，切换实例的案例由 `--secondary-base-url` 指定。脚本只调用问答入口，默认逐条发一次。需要登录的角色使用 `MINIAPP_SMOKE_ATHLETE_TOKEN`、`MINIAPP_SMOKE_ADMIN_TOKEN` 或 `MINIAPP_SMOKE_OTHER_ADMIN_TOKEN` 中对应的测试令牌。报告保留案例编号、断言结果和延迟。

```bash
python3 scripts/miniapp_assistant_smoke.py --base-url "$SMOKE_API_BASE" --cases "$SMOKE_CASES"
```

案例文件是 JSON 数组。`kind` 可标记 `clarification`、`safe_refusal` 或故障注入的 `tool_failure`。`conversation_from` 引用前一案例的会话以核对追问。HTTP 200 的默认断言包含业务码 200 和问答版本 2。失败断言或意外的工具故障会使脚本返回非零状态。

```json
[
  {
    "id": "guest-public-entry",
    "role": "guest",
    "request": {"message": "有哪些公开赛事？"},
    "expect": {"fields": {"data.privateContent": false}}
  }
]
```

本地回环管理端口仍执行 JWT 过滤。此次验收用合成账号的有效令牌读取 `/actuator/prometheus`，并核对问答耗时、上游故障、限流和会话过期计数。预发布采集需配置相应凭据。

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
| `POST /api/ai/miniapp/chat` | 登录报名账号的常规赛事问答，返回 JSON |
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
