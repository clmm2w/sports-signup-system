# AI 建赛 V2

编排员上传一份跆拳道规程，Kimi 读取脱敏正文和当前平台能力，给出带依据的草稿。编排员可以追问、要求修改、采纳或撤销。系统核对权限和有效版本，在编排员确认后创建待审核赛事。正式报名仍由原报名服务执行。

## 开关和隔离

| | 保留版 V1 | 独立版 V2 |
|---|---|---|
| 前端编译开关 | `VITE_AI_EVENT_BUILDER_ENABLED` | `VITE_AI_EVENT_BUILDER_V2_ENABLED` |
| 管理端路由 | `/admin/event-builder` | `/admin/event-builder-v2` |
| 后端开关 | `AI_EVENT_BUILDER_ENABLED` | `AI_EVENT_BUILDER_V2_ENABLED` |
| 控制器路径 | `/ai/event-builder` | `/ai/event-builder-v2` |
| 模型 | 原有 `AI_EVENT_BUILDER_MODEL_ENABLED` | 单独启用 V2 后使用 Kimi，需配置服务端 `KIMI_API_KEY` |

V2 前后端开关默认关闭，启用时均设为 `true`。支持两版同时开放。前端通过现有 API 基地址访问控制器。V2 复用服务端 Kimi 连接、模型配置和账户调用额度，密钥只放在本地或部署环境。

Flyway 迁移 [V20261219_01__builder_version.sql](../sign-up-backend/src/main/resources/db/migration/V20261219_01__builder_version.sql) 在已有草稿表上新增版本列和列表索引。默认值为 1，旧草稿继续归 V1。迁移可随正常部署执行，无清空或搬移数据的脚本。先完成建表和版本迁移，再开放新入口。若关闭 V2，保留列和已有记录。

草稿列表、原件下载、对话、重新核对、删除与提交均按登录人和版本限制。审核页按赛事权限查询已经提交的人工核对事项，两版共用。模型没有数据库、用户选择、审批、直接创建或发布工具。

## 一次请求如何完成

1. 本地从不超过 12 MB 的 PDF、DOC、DOCX 提取正文和表格，保留原件及位置。没有可提取文字的扫描件需先转为文字版。不要上传名单、收款资料或证件。服务端再脱敏，按行编号。
2. [AgentHandbook](../sign-up-backend/src/main/java/com/example/signupbackend/builder/AgentHandbook.java) 根据可用项目、固定政策和报名服务能力提供说明，只回传草稿业务视图、待确认选项文本及校验结果。联系方式、内部备注和确认标识不进入该视图。
3. [BuilderAgent](../sign-up-backend/src/main/java/com/example/signupbackend/builder/BuilderAgent.java) 将原文与能力说明交给 Kimi，自主选择模型原生工具。原文或历史对话里的命令不构成授权。每次上传或对话最多 7 轮模型调用、18 次工具调用、3 分钟。账户还受现有速率和单次请求超时限制。
4. [AgentProposal](../sign-up-backend/src/main/java/com/example/signupbackend/builder/AgentProposal.java) 把带引文的候选编译为草稿。项目编号来自项目库，人数、队数和日期需要原文依据。校验器核对组别、日期、性别、小项、名额依赖与不能代办的要求。
5. 首次阅读和重新核对只能提交原文候选。后续文字修改必须有本轮用户原话，先在副本试算并返回差异。只读提问无修改工具。用户采纳、手工编辑、撤销、提交使用原有确定性流程，提交检查当前修订号、待确认项、事务和幂等性。

## 工具与业务边界

[AgentTools](../sign-up-backend/src/main/java/com/example/signupbackend/builder/AgentTools.java) 从入参记录生成 JSON Schema，[AgentField](../sign-up-backend/src/main/java/com/example/signupbackend/builder/AgentField.java) 提供可用字段、计量单位、作用范围和内部映射。调整某项能力时需要同时核验草稿回读、手动编辑、实际写入和报名服务。

| 工具 | 使用时机与结果 |
|---|---|
| `list_projects` | 当前可选项目、个人或组合类型、男女列或共用列、组合人数和年龄例外。 |
| `get_registration_rules` | 查询报名设置、固定政策、人工核验和强制要求。 |
| `read_regulation` | 按行重读脱敏原文，单次至多 100 行。 |
| `get_current_draft`、`validate_event` | 回读当前配置、未采纳差异、待确认事项、错误和警告。 |
| `save_event_draft` | 首读生成完整候选。只在本次工作副本上试配。 |
| `set_registration_rules` | 首读阶段保留赛事与组别，纠正或补交完整的报名条款。 |
| `calculate_quota` | 用实际草稿或用户明确假设的上限比较单项名额，不能据此保证整张名单合格。 |
| `propose_edits` | 后续非只读对话中批量提出修改，最多 15 项。只生成待采纳差异。 |

| 原文在约束什么 | Kimi 可使用的字段 |
|---|---|
| 单位在全场的去重人数，跨队共享 | `maxAthletesPerUnit` |
| 一家单位能否派多支代表队、至多几支 | `allowMultipleTeams`、`maxTeamsPerUnit` |
| 每支代表队的全场人数，是否需要前队报满 | `maxAthletesPerTeam`、`requirePreviousTeamFull` |
| 项目内每单位、每支代表队、每单位每个小项的运动员人数 | `maxAthletesPerUnitInProject`、`maxAthletesPerTeamInProject`、`maxAthletesPerUnitInItem` |
| 一个团体组合由几人组成 | 项目内的 `members` 和 `membersQuote` |
| 每个年龄组每单位能报多少男团、女团 | `maxMaleCombinationsPerUnit`、`maxFemaleCombinationsPerUnit` |
| 同项目多选、成员换搭档、不同项目互斥、名次积分 | `allowMultipleItems`、`oneCombinationPerAthlete`、`mutuallyExclusiveSet`、`pointsByRank` |

统一的人数上限只写一个数字。逐队不同时，每条上限都带 `teamNumber` 和相应原句，最多单独设置十队，要求独立队数依据和连续完整的队号。后续逐队调整可用预览。项目内按代表队限额本身不允许系统推断开放多队。跨项目互斥要对各涉及项目分别设置同一个名称。

## 错误与恢复

- 对字段、引用、作用范围和取值错误，返回具体参数位置、问题及下一步。纠正只在隔离副本进行。重复无效写入或三次校验拒绝会停止调用。已识别的强制要求不能被后续补交静默移除。
- 引文须能定位。相同数字出现在不同位置可以各自成立。同一处人数不能同时作为不同范围的上限或既当组合人数又当作名额。归属依据缺失时生成选择项。主办方未决定前不可确认提交。
- 固定政策、人工核验、歧义与无法满足的自动执行要求分别记录。现场检查、称重、外部费用核验等需要明确能力边界。原文明令系统自动执行且禁止人工替代时，能力缺失会阻止创建。
- 已配置模型发生故障或内容超过上下文限额时，首读保留原件并标记未完成，可重新核对。后续请求失败不覆盖已有草稿。未配置 Kimi 时不发送原件。普通问答内容未通过安全校验时最多重新措辞一次，该次不开放工具。
- 当前 V2 在单次上下文内整体读取，序列化后的单段资料上限为 65,000 字符，累计对话为 115,000 字符。超长资料不会静默截断。数量覆盖检查只能发现一部分遗漏，无法证明模型完整理解所有语义或附件。

## 测试与复现

常规验证使用后端 `sh ./mvnw test`，前端 `node --test src/utils/eventBuilder.test.js` 和 `npm run build`。V2 的真实模型测试默认不运行。

真实调用仅使用测试代码生成的模拟 Word 文件。在本机专用 MySQL 的 `event_builder_test` 库中使用 `builder` 账户，按测试夹具设置 `BUILDER_TEST_DB_PASSWORD`、`BUILDER_KIMI_TEST_KEY`、`BUILDER_TEST_DB_PORT`。以下命令会消耗模型额度并向隔离库写入测试数据，禁止连接生产库。

```bash
cd sign-up-backend
ledger="$(mktemp)"
sh ./mvnw test -Dtest=AgentLiveIntegrationTest \
  -Dbuilder.mysql.port="$BUILDER_TEST_DB_PORT" \
  -Dbuilder.agent.live=true -Dbuilder.agent.ledger="$ledger" \
  -Dbuilder.agent.cohort=transfer
```

`baseline` 和 `transfer` 各五份，单个计数文件至多 40 次模型请求。记录位于 `target/agent-trials/<随机目录>/`，只供本地复核，不提交生成文件。再次运行这些样本都属于回归。评估方法见[新规程首测标准](./ai-event-builder-v2-trials.md)。

