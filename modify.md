# Modify Notes

> 后续新对话先读本文件，快速理解最近一次围绕后台报名统计和登录态处理的改动背景。新增变更请继续按时间追加维护。

## 2026-07-19 参赛报名统计面板改造

### 背景

后台 `参赛报名` 页面原来的统计卡包含：

- `参赛项目`
- `参赛单位`
- `参赛人/队伍`
- `个人报名`
- `团队/混双`

其中 `参赛项目` 实际是报名项目明细条数，`参赛人/队伍` 对团队和混双只按队伍/组合算 1 个，不是自然人运动员数量，业务含义容易误解。

用户明确需要的是：某个赛事已审核通过报名中的运动员人数，且同一个运动员报名多个项目只算 1 人。口径应接近秩序册“各代表队人数统计表”中的运动员统计。

### 当前改动

改动位置：

- `sign-up-frontend/src/composables/useSingleSignupStats.js`
- `sign-up-frontend/src/views/admin/modules/SingleSignup.vue`
- `sign-up-frontend/src/views/admin/organizer/OrganizerSingleSignup.vue`

统计口径：

- 页面数据源仍然是 `loadSingleSignupsFromBackend()` 中筛选后的 `status === 'approved'` 报名明细。
- `运动员人数` 现在按运动员去重统计。
- 普通个人报名优先使用 `athleteId` 去重。
- 团队/混双报名会展开 `members`，按成员里的 `athleteId` 去重。
- 如果没有 `athleteId`，用 `unitId + name` 兜底，避免完全丢失统计。

页面展示调整：

- 删除 `参赛项目` 统计卡。
- 删除 `参赛人/队伍` 统计卡。
- 新增 `运动员人数` 统计卡。
- `个人报名` 改名为 `个人项目数`。
- `团队/混双` 改名为 `团队/混双项目数`。

### 验证

已执行：

```bash
cd sign-up-frontend
npm run build
```

构建通过。

同时用 Node 做过一个小样例验证：同一个运动员报名多个个人项目只算 1 人，团队/混双成员会展开计入运动员人数。

### 注意事项

- 当前统计是在前端基于已加载的报名明细计算，不是后端 SQL 聚合。
- 如果以后报名数据量很大，建议新增后端统计接口，用 SQL 直接 `COUNT(DISTINCT athlete_id)`，并同时覆盖 `signup_participant_member.athlete_id`。
- 如果需要和秩序册完全一致，需要注意秩序册当前去重 key 是 `athleteId + name`，无 `athleteId` 时按姓名兜底；本次前端统计是优先按 `athleteId`，无 ID 时按 `unitId + name`。

## 2026-07-19 未授权重新登录处理

### 背景

之前用户遇到 `未授权，请重新登录` 时，有些页面只显示顶部提示或普通弹窗，不会自动跳转到登录页。用户不一定知道需要手动去登录页重新登录。

### 当前逻辑

文件：

- `sign-up-frontend/src/utils/api.js`

处理方式：

- HTTP `401` 会统一处理。
- 后端业务响应 `code === 401` 也会统一处理。
- 登录/注册接口自身的 401 不触发跳转，避免账号密码错误时错误跳转。
- 触发未授权后会清理本地登录态：
  - `token`
  - `user`
  - `boyue_auth_user`
- 弹出 `未授权，请重新登录`。
- 用户点确定后跳转到 `/login?redirect=当前页面`。
- 已处理的 401 不再继续传给页面自己的 `catch`，避免二次弹窗。

### 注意事项

- 该逻辑依赖浏览器 `window.alert`，用户必须点确定后才会跳转。
- 登录成功后，登录页会读取 `redirect` 并跳回原页面。
- 如果未来改成全局自定义确认弹窗，需要保留“确认后跳转”和“防重复弹窗”的行为。
