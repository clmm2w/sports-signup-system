# Tasks

## 后端开发

- [ ] Task 1: 创建 AthleteEventNumber 实体类
  - [ ] 创建 `AthleteEventNumber.java` 实体类，包含 id, athleteId, eventId, athleteNumber, createdAt, updatedAt 字段

- [ ] Task 2: 创建 Mapper 层
  - [ ] 创建 `AthleteEventNumberMapper.java` 接口
  - [ ] 创建 `AthleteEventNumberMapper.xml` SQL映射文件
  - [ ] 实现方法：findByAthleteAndEvent, findByEvent, getNextNumber, insert, update

- [ ] Task 3: 创建 Service 层
  - [ ] 创建 `AthleteEventNumberService.java` 接口
  - [ ] 创建 `AthleteEventNumberServiceImpl.java` 实现类
  - [ ] 实现号码生成逻辑：3位数字格式，全局递增

- [ ] Task 4: 修改报名流程
  - [ ] 修改 `SignupServiceImpl.java`，在保存报名详情时检查并分配号码
  - [ ] 实现逻辑：检查运动员是否已有号码，无则自动分配

- [ ] Task 5: 修改导出功能
  - [ ] 修改 `useSignupExport.js` 对应的后端逻辑，导出时包含运动员号码

## 前端开发

- [ ] Task 6: 修改用户报名页面
  - [ ] 修改 `EventDetailView.vue`，显示运动员号码

- [ ] Task 7: 修改单位管理页面
  - [ ] 修改 `UnitDetailView.vue`，显示运动员号码

- [ ] Task 8: 修改承办方报名管理页面
  - [ ] 修改 `OrganizerSignupManagement.vue`，显示运动员号码

- [ ] Task 9: 修改报名详情页面
  - [ ] 修改 `SingleSignup.vue` 和 `OrganizerSingleSignup.vue`，显示运动员号码

- [ ] Task 10: 修改导出功能
  - [ ] 修改 `useSignupExport.js`，导出Excel包含号码列

## Task Dependencies
- Task 4 依赖 Task 1, 2, 3
- Task 5 依赖 Task 4
- Task 6-10 依赖 Task 4, 5
