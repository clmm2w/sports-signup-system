## 怎么判定一份规程通过

本地 Spring Boot 读入 4 份 PDF、4 份 DOCX、2 份 DOC，真实调用 `kimi-k2.6`，写入独立的本机 MySQL。规程按既有赛事的版式和业务规则仿写，人物、单位、运动员及数据均为模拟。未经授权的原件、线上库和线上文件存储均未用于这次模型测试。

1. **第一次生成。** 对照预先整理的赛名、主办方、场馆、日期、项目、组别、出生起止日、男女级别、加号、积分、组合人数、限额及待确认项。用 SHA-256 固定 10 份输入，逐级别比对。多问、少问、错配、解析降级分别记下。组数按项目累计，同组男女分列计小项。
2. **只读追问。** 每份问一个有多个子问题的问题。记录原答与响应时间，比较提问前后的完整配置。按问题核对必答事实和禁止声称的能力，自动检查只能筛出部分问题。反向测试故意将“第三人被拒”改成“可以报名”，即使人数正确也必须失败。
3. **用户确认。** 隔离测试加唯一名称后缀、填写“测试组委会”，统一把缺少的报名开始设为北京时间 2026 年 12 月 18 日 00:00。下表中的人为选择仅供验证，不代表主办方实际决定。
4. **保存回读。** 编排员明确确认后，服务端写入待审核赛事，校验赛事、项目、组别、小项、积分、名额及原件。相同版本再次提交返回同一赛事。待审核时尝试报名应被拒绝。
5. **报名。** 只在临时库内模拟审核通过、移动到可报名时间窗，保留组别出生日期。用虚拟单位和运动员调用报名服务，核对提交结果和失败原因。合规时查待审报名与明细条数，拒绝时查无残留报名或参加人。自动化提交不等同于真实用户试用。

| 规程 | 组 / 项 | 最初符合预期 | 重点核验或测试选择 |
|---|---:|---:|---|
| 01 江汀 | 6 / 40 | 9 / 9 | 2026 年赛名、2027 年赛程都保留。9 月 1 日分界，每单位竞技每级 3 人，品势限选一套 |
| 02 松浦 | 5 / 66 | 4 / 5 | 同级 2 人，加号单独计级，0.3 kg 上浮、复称、并级留给现场 |
| 03 云津 | 6 / 10 | 6 / 8 | 个人、混双、团体允许跨项。换搭档仍按同一运动员判重，核对前六名积分 |
| 04 星港 | 4 / 16 | 4 / 7 | 竞速每单位跨队共 2 人，兼两动作只占 1 人。另用副本加开品势验证限额不扩至全场 |
| 05 兰溪湾 | 3 / 6 | 4 / 5 | 3 人组队，每组男女各 1 队。坚持自动称总重时暂停，接受现场核对后再提交 |
| 06 青峦 | 6 / 27 | 4 / 8 | 一队满 30 人后可开二队，最多两队。减员仅是称重后处理 |
| 07 晨屿 | 4 / 10 | 6 / 7 | 舞蹈每组 5 人、不限性别。体适能每人限一项，可另报舞蹈 |
| 08 桐岚 | 6 / 20 | 6 / 7 | 选择含截止日、含出生边界、竞速每单位每组每性别每动作 2 人、允许兼报 |
| 09 南泓 | 4 / 23 | 4 / 6 | 竞技 A、B 组重叠，B 组起日改为 2014-01-01。声明 20、实际 19，确认按 19 级执行。每校 12 人，竞技与品势二选一 |
| 10 鹤川 | 6 / 31 | 3 / 7 | 亲子品势另收纸质表。假定可分队，竞速每支代表队 2 人，两动作不可兼报 |
| 合计 | 50 / 249 | 50 / 69 | 原 69 次提交预期包含 28 次通过和 41 次按指定原因拦截 |

### 之前的失败和改动

| 阶段 | 首次观察 | 后续处理 |
|---|---|---|
| 本地生成、Kimi 复核 | 原 69 次提交有 12 次误放行、3 次误拒、4 次拒绝原因错误。仅看 249 个小项会漏掉这些问题 | 补上跨队去重、人数范围、互斥、前队报满、最多队数和按运动员判重。原路径重测 69/69，仍不能证明模型能独立生成 |
| 从原文生成，第 1 轮 | 10 份均得到项目表，0 份通过完整严格验收。出现字段类型错误、全场和项目限额混淆、待确认项遗漏与重复 | 将人员名额拆成对象、统计范围、计数单位、强制程度、原文依据。模型看不到测试预期或本地解析出的答案 |
| 第 2 轮 | 01、02、03、05、06 走完 35 次报名，余下 5 份在中间环节未通过。首测 A 至 I 仅 B、F 完成报名，I 正确拦住矛盾数字 | 核对引用和声明数。增加反例，防止把单一项目的上限扩大到整场 |
| 第 3 轮 | 仅 02、04、06 通过严格验收。01、03、05、07、10 多问，08 猜测限额对象且混淆兼报，09 把每校 12 人同时当成每队 12 人 | 让模型区分运动员、组合、工作人员及明确不限人数。独立核对名额归属和分队依据。对话变更改为按结构化字段执行，建议选项必须由用户点选 |

同一规程重复请求的结果会变化。各轮中途失败均保留，未执行到的报名场景不作为成功。早期每次调用按实际返回记录，后续批量测试按至少 22 秒间隔安排请求，以减少实测遇到的限流。批量耗时不代表用户等待时间。

## 本地复验

- 后端 Java 17。准备**可销毁的独立 MySQL**，仅监听本机。建空库 `event_builder_test`，账号 `builder` 只需测试库权限。环境变量 `BUILDER_TEST_PORT` 和 `BUILDER_TEST_DB_PASSWORD` 提供端口和密码。会执行 Flyway，写入模拟账号、草稿、赛事、附件和报名，结束后销毁临时实例。
- 把测试包内的 `规程` 文件夹放在 `output/ai-event-builder-10/`。普通测试不调用真实 Kimi。仅在确认模拟文件允许发送、且接受调用费用后，为测试进程设置 `BUILDER_KIMI_TEST_KEY`。不要把密钥写进文件或命令历史。输出目录仅用于这些模拟规程，换轮前另存，避免混入前次结果。
- `V20261218_03__entry_policy.sql` 是新增字段迁移，默认不对既有赛事加限制。在独立测试库验证过，上线前应在预发布副本测试与所有报名写入端的兼容性。测试用的改审核状态、移动时间窗操作只能用于临时库。

```sh
cd sign-up-backend
sh ./mvnw test
sh ./mvnw test -Dtest=SimulatedBuilderIntegrationTest,ParaphraseBuilderIntegrationTest,LiveBuilderConversationTest,UnseenBuilderIntegrationTest \
  -Dbuilder.mysql.port="$BUILDER_TEST_PORT" \
  -Dbuilder.samples="$PWD/../output/ai-event-builder-10/规程" \
  -Dbuilder.samples.live=true
sh ./mvnw test -Dtest=BuilderAnswerFactsTest -Dbuilder.answers="$PWD/target/builder-live"
cd ../sign-up-frontend
node --test src/utils/*.test.js
VITE_API_BASE_URL=/api npm run build
```

用 `-Dbuilder.samples.only=04,08,chat` 可单独复测示例中的两个文件和对话流程。仅选部分样本时不要把历史文件当成本轮整套回答。首次配置保存在 `target/builder-live/*-initial.json`，十份原题问答是 `01.json` 至 `10.json`，通过完整验证后才写入 `*-verified.json`。

### 代码与验收入口

- [从原文提取的结构](../sign-up-backend/src/main/java/com/example/signupbackend/builder/RegulationProposal.java) 和 [有依据的规则如何落到配置](../sign-up-backend/src/main/java/com/example/signupbackend/builder/ProposalRules.java)。
- [逐项目、日期和级别预期](../sign-up-backend/src/test/java/com/example/signupbackend/builder/SampleRegulationExpectations.java)、[十份真实调用](../sign-up-backend/src/test/java/com/example/signupbackend/builder/SimulatedBuilderIntegrationTest.java) 和 [报名边界](../sign-up-backend/src/test/java/com/example/signupbackend/builder/SampleSignupChecks.java)。
- [A 至 I 对照](../sign-up-backend/src/test/java/com/example/signupbackend/builder/ParaphraseBuilderIntegrationTest.java)、[J 至 O 独立预标注](../sign-up-backend/src/test/java/com/example/signupbackend/builder/UnseenBuilderIntegrationTest.java)、[自然语言修改与实报](../sign-up-backend/src/test/java/com/example/signupbackend/builder/LiveBuilderConversationTest.java)。
- [开发交接](./ai-event-builder-handoff.md)、[编排员操作](./ai-event-builder.md) 与 [未关闭的问题](./ai-event-builder-remediation.md)。
